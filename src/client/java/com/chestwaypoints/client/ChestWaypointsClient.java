package com.chestwaypoints.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Client-side chest waypoints: draws a beacon-style beam above the nearest chests.
 * Nothing here touches the server, so it is safe on any server and in singleplayer.
 */
public class ChestWaypointsClient implements ClientModInitializer {
	public static final String MOD_ID = "chestwaypoints";

	// ---- Tweak these to taste ----
	/** How many of the nearest chests get a waypoint. */
	private static final int MAX_WAYPOINTS = 5;
	/** How far (in chunks) around the player to look for chests. Capped by your render distance anyway. */
	private static final int SEARCH_RADIUS_CHUNKS = 8;
	/** Only chests within this many blocks count. */
	private static final double MAX_DISTANCE = 128.0;
	/** Beam length above the chest, in blocks. */
	private static final double BEAM_HEIGHT = 256.0;
	/** Re-scan for chests every this many ticks (20 ticks = 1 second). */
	private static final int SCAN_INTERVAL_TICKS = 10;
	/** Show a "Chest 42m" label above each chest. */
	private static final boolean SHOW_LABELS = true;

	private static final int NEAREST_COLOR = ARGB.color(255, 255, 200, 40); // gold
	private static final int OTHER_COLOR = ARGB.color(255, 60, 220, 255); // cyan

	private static KeyMapping toggleKey;
	private static boolean enabled = true;
	private static int tickCounter = 0;
	/** Nearest chests first. Replaced wholesale on every scan. */
	private static List<BlockPos> waypoints = List.of();

	@Override
	public void onInitializeClient() {
		loadState();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		toggleKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.chestwaypoints.toggle", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, category));

		ClientTickEvents.END_CLIENT_TICK.register(ChestWaypointsClient::onClientTick);
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(ChestWaypointsClient::renderBeams);
		if (SHOW_LABELS) {
			LevelRenderEvents.BEFORE_GIZMOS.register(ChestWaypointsClient::renderLabels);
		}
	}

	// ------------------------------------------------------------------ ticking

	private static void onClientTick(Minecraft client) {
		while (toggleKey.consumeClick()) {
			enabled = !enabled;
			saveState();
			waypoints = List.of();
			tickCounter = SCAN_INTERVAL_TICKS; // rescan immediately when turned on
			if (client.player != null) {
				client.player.sendSystemMessage(Component.translatable(
						enabled ? "message.chestwaypoints.on" : "message.chestwaypoints.off"));
			}
		}

		LocalPlayer player = client.player;
		ClientLevel level = client.level;

		if (!enabled || player == null || level == null) {
			waypoints = List.of();
			return;
		}

		if (++tickCounter >= SCAN_INTERVAL_TICKS) {
			tickCounter = 0;
			waypoints = scanForChests(level, player);
		}
	}

	private static List<BlockPos> scanForChests(ClientLevel level, LocalPlayer player) {
		double px = player.getX();
		double py = player.getY();
		double pz = player.getZ();
		int centerChunkX = Mth.floor(px) >> 4;
		int centerChunkZ = Mth.floor(pz) >> 4;
		double maxDistSq = MAX_DISTANCE * MAX_DISTANCE;

		record Found(BlockPos pos, double distSq) { }
		List<Found> found = new ArrayList<>();

		for (int dx = -SEARCH_RADIUS_CHUNKS; dx <= SEARCH_RADIUS_CHUNKS; dx++) {
			for (int dz = -SEARCH_RADIUS_CHUNKS; dz <= SEARCH_RADIUS_CHUNKS; dz++) {
				ChunkAccess access = level.getChunk(centerChunkX + dx, centerChunkZ + dz, ChunkStatus.FULL, false);

				if (!(access instanceof LevelChunk chunk)) {
					continue; // not loaded
				}

				// ChestBlockEntity also covers trapped chests.
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (be instanceof ChestBlockEntity && !be.isRemoved()) {
						BlockPos pos = be.getBlockPos();
						double ddx = pos.getX() + 0.5 - px;
						double ddy = pos.getY() + 0.5 - py;
						double ddz = pos.getZ() + 0.5 - pz;
						double distSq = ddx * ddx + ddy * ddy + ddz * ddz;

						if (distSq <= maxDistSq) {
							found.add(new Found(pos.immutable(), distSq));
						}
					}
				}
			}
		}

		found.sort((a, b) -> Double.compare(a.distSq(), b.distSq()));
		List<BlockPos> result = new ArrayList<>(Math.min(MAX_WAYPOINTS, found.size()));

		for (int i = 0; i < found.size() && i < MAX_WAYPOINTS; i++) {
			result.add(found.get(i).pos());
		}

		return List.copyOf(result);
	}

	// ---------------------------------------------------------------- rendering

	private static void renderBeams(LevelRenderContext context) {
		List<BlockPos> current = waypoints;

		if (!enabled || current.isEmpty()) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.translate(-camera.x, -camera.y, -camera.z);

		for (int i = 0; i < current.size(); i++) {
			BlockPos pos = current.get(i);
			int base = i == 0 ? NEAREST_COLOR : OTHER_COLOR;
			double cx = pos.getX() + 0.5;
			double cz = pos.getZ() + 0.5;
			double dist = Math.sqrt(camera.distanceToSqr(cx, pos.getY() + 0.5, cz));

			// Widen the beam with distance so it stays easy to spot from far away.
			double half = 0.15 + Math.min(dist * 0.006, 0.9);
			double bottom = pos.getY() + 1.0;
			double top = bottom + BEAM_HEIGHT;

			AABB inner = new AABB(cx - half, bottom, cz - half, cx + half, top, cz + half);
			AABB outer = new AABB(cx - half * 1.8, bottom, cz - half * 1.8, cx + half * 1.8, top, cz + half * 1.8);
			int innerColor = withAlpha(base, 0.75f);
			int outerColor = withAlpha(base, 0.22f);

			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.debugFilledBox(),
					(pose, buffer) -> {
						drawFilledBox(pose, buffer, inner, innerColor);
						drawFilledBox(pose, buffer, outer, outerColor);
					});
		}

		poseStack.popPose();
	}

	private static void renderLabels(LevelRenderContext context) {
		List<BlockPos> current = waypoints;

		if (!enabled || current.isEmpty()) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;

		for (int i = 0; i < current.size(); i++) {
			BlockPos pos = current.get(i);
			Vec3 labelPos = new Vec3(pos.getX() + 0.5, pos.getY() + 2.2, pos.getZ() + 0.5);
			long metres = Math.round(Math.sqrt(camera.distanceToSqr(labelPos)));
			TextGizmo.Style style = i == 0
					? TextGizmo.Style.forColorAndCentered(NEAREST_COLOR)
					: TextGizmo.Style.whiteAndCentered();
			Gizmos.billboardText("Chest  " + metres + "m", labelPos, style);
		}
	}

	private static int withAlpha(int argb, float alpha) {
		return ARGB.color(Math.round(alpha * 255.0f), ARGB.red(argb), ARGB.green(argb), ARGB.blue(argb));
	}

	/** Same quad layout Fabric API's own render test uses for {@code RenderTypes.debugFilledBox()}. */
	private static void drawFilledBox(PoseStack.Pose pose, VertexConsumer vc, AABB b, int color) {
		float x0 = (float) b.minX, y0 = (float) b.minY, z0 = (float) b.minZ;
		float x1 = (float) b.maxX, y1 = (float) b.maxY, z1 = (float) b.maxZ;
		// North
		vc.addVertex(pose, x0, y0, z0).setColor(color);
		vc.addVertex(pose, x1, y0, z0).setColor(color);
		vc.addVertex(pose, x1, y1, z0).setColor(color);
		vc.addVertex(pose, x0, y1, z0).setColor(color);
		// South
		vc.addVertex(pose, x1, y0, z1).setColor(color);
		vc.addVertex(pose, x0, y0, z1).setColor(color);
		vc.addVertex(pose, x0, y1, z1).setColor(color);
		vc.addVertex(pose, x1, y1, z1).setColor(color);
		// West
		vc.addVertex(pose, x0, y0, z1).setColor(color);
		vc.addVertex(pose, x0, y0, z0).setColor(color);
		vc.addVertex(pose, x0, y1, z0).setColor(color);
		vc.addVertex(pose, x0, y1, z1).setColor(color);
		// East
		vc.addVertex(pose, x1, y0, z0).setColor(color);
		vc.addVertex(pose, x1, y0, z1).setColor(color);
		vc.addVertex(pose, x1, y1, z1).setColor(color);
		vc.addVertex(pose, x1, y1, z0).setColor(color);
		// Top
		vc.addVertex(pose, x0, y1, z0).setColor(color);
		vc.addVertex(pose, x1, y1, z0).setColor(color);
		vc.addVertex(pose, x1, y1, z1).setColor(color);
		vc.addVertex(pose, x0, y1, z1).setColor(color);
		// Bottom
		vc.addVertex(pose, x0, y0, z1).setColor(color);
		vc.addVertex(pose, x1, y0, z1).setColor(color);
		vc.addVertex(pose, x1, y0, z0).setColor(color);
		vc.addVertex(pose, x0, y0, z0).setColor(color);
	}

	// -------------------------------------------------------- remember on/off

	private static Path stateFile() {
		return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".properties");
	}

	private static void loadState() {
		Path file = stateFile();

		if (!Files.exists(file)) {
			return;
		}

		try (InputStream in = Files.newInputStream(file)) {
			Properties props = new Properties();
			props.load(in);
			enabled = Boolean.parseBoolean(props.getProperty("enabled", "true"));
		} catch (IOException ignored) {
			// Fall back to the default (enabled).
		}
	}

	private static void saveState() {
		Properties props = new Properties();
		props.setProperty("enabled", Boolean.toString(enabled));

		try (OutputStream out = Files.newOutputStream(stateFile())) {
			props.store(out, "Chest Waypoints - toggled in-game with the keybind in Controls");
		} catch (IOException ignored) {
			// Not fatal; the setting just won't persist.
		}
	}
}
