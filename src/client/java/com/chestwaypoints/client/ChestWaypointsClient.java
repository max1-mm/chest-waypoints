package com.chestwaypoints.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/**
 * Client-side waypoints: draws a beacon-style beam above the nearest chests (and other blocks and
 * entities you pick in the menu). Nothing here touches the server, so it is safe on any server
 * and in singleplayer.
 */
public class ChestWaypointsClient implements ClientModInitializer {
	public static final String MOD_ID = "chestwaypoints";

	// ---- Tweak these to taste ----
	/** How many of the nearest blocks (chests, barrels, ...) get a waypoint. */
	private static final int MAX_BLOCK_WAYPOINTS = 5;
	/** How many of the nearest selected entities get a waypoint. */
	private static final int MAX_ENTITY_WAYPOINTS = 10;
	/** Beam length above the block or entity, in blocks. */
	private static final double BEAM_HEIGHT = 256.0;
	/** Re-scan every this many ticks (20 ticks = 1 second). */
	private static final int SCAN_INTERVAL_TICKS = 10;
	/** Show a "Chest 42m" label above each waypoint. */
	private static final boolean SHOW_LABELS = true;

	private static final int NEAREST_BLOCK_COLOR = ARGB.color(255, 255, 200, 40); // gold
	private static final int BLOCK_COLOR = ARGB.color(255, 60, 220, 255); // cyan
	private static final int ENTITY_COLOR = ARGB.color(255, 120, 255, 80); // lime green

	/** One beam: either a block position (chest, barrel, ...) or a live entity that can move. */
	private static final class Waypoint {
		private final BlockPos blockPos; // null for entities
		private final Entity entity; // null for blocks
		private final String label;
		private final int color;

		private Waypoint(BlockPos blockPos, Entity entity, String label, int color) {
			this.blockPos = blockPos;
			this.entity = entity;
			this.label = label;
			this.color = color;
		}

		static Waypoint ofBlock(BlockPos pos, String label, int color) {
			return new Waypoint(pos, null, label, color);
		}

		static Waypoint ofEntity(Entity entity, String label, int color) {
			return new Waypoint(null, entity, label, color);
		}

		boolean isValid() {
			return entity == null || !entity.isRemoved();
		}

		/** Centre of the block, or the entity's current position. */
		double x() {
			return entity != null ? entity.getX() : blockPos.getX() + 0.5;
		}

		/** Bottom of the block, or the entity's feet. */
		double y() {
			return entity != null ? entity.getY() : blockPos.getY();
		}

		double z() {
			return entity != null ? entity.getZ() : blockPos.getZ() + 0.5;
		}

		/** How far above {@link #y()} the label floats. */
		double labelHeight() {
			return entity != null ? 3.0 : 2.2;
		}
	}

	private static KeyMapping menuKey;
	private static int tickCounter = 0;
	/** Blocks first (nearest first), then entities (nearest first). Replaced wholesale on every scan. */
	private static List<Waypoint> waypoints = List.of();

	@Override
	public void onInitializeClient() {
		ChestWaypointsConfig.load();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		menuKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.chestwaypoints.open_menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, category));

		ClientTickEvents.END_CLIENT_TICK.register(ChestWaypointsClient::onClientTick);
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(ChestWaypointsClient::renderBeams);
		if (SHOW_LABELS) {
			LevelRenderEvents.BEFORE_GIZMOS.register(ChestWaypointsClient::renderLabels);
		}
	}

	// ------------------------------------------------------------------ ticking

	private static void onClientTick(Minecraft client) {
		while (menuKey.consumeClick()) {
			if (client.player != null && client.gui.screen() == null) {
				client.gui.setScreen(new ChestWaypointsScreen());
			}
		}

		LocalPlayer player = client.player;
		ClientLevel level = client.level;

		if (!ChestWaypointsConfig.isEnabled() || player == null || level == null) {
			waypoints = List.of();
			tickCounter = SCAN_INTERVAL_TICKS; // rescan right away when it comes back on
			return;
		}

		if (++tickCounter >= SCAN_INTERVAL_TICKS) {
			tickCounter = 0;
			waypoints = scan(level, player);
		}
	}

	private static List<Waypoint> scan(ClientLevel level, LocalPlayer player) {
		List<Waypoint> result = new ArrayList<>();
		scanBlocks(level, player, result);
		scanEntities(level, player, result);
		return List.copyOf(result);
	}

	private static void scanBlocks(ClientLevel level, LocalPlayer player, List<Waypoint> out) {
		List<WaypointTarget> wanted = new ArrayList<>();

		for (WaypointTarget target : WaypointTarget.values()) {
			if (ChestWaypointsConfig.isTargetEnabled(target)) {
				wanted.add(target);
			}
		}

		if (wanted.isEmpty()) {
			return;
		}

		double px = player.getX();
		double py = player.getY();
		double pz = player.getZ();
		int range = ChestWaypointsConfig.getRange();
		double maxDistSq = (double) range * range;
		int radiusChunks = (range >> 4) + 1;
		int centerChunkX = Mth.floor(px) >> 4;
		int centerChunkZ = Mth.floor(pz) >> 4;

		record Found(BlockPos pos, WaypointTarget target, double distSq) { }
		List<Found> found = new ArrayList<>();

		for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
			for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
				ChunkAccess access = level.getChunk(centerChunkX + dx, centerChunkZ + dz, ChunkStatus.FULL, false);

				if (!(access instanceof LevelChunk chunk)) {
					continue; // not loaded
				}

				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (be.isRemoved()) {
						continue;
					}

					WaypointTarget match = null;

					for (WaypointTarget target : wanted) {
						if (target.matches(be)) {
							match = target;
							break;
						}
					}

					if (match == null) {
						continue;
					}

					BlockPos pos = be.getBlockPos();
					double ddx = pos.getX() + 0.5 - px;
					double ddy = pos.getY() + 0.5 - py;
					double ddz = pos.getZ() + 0.5 - pz;
					double distSq = ddx * ddx + ddy * ddy + ddz * ddz;

					if (distSq <= maxDistSq) {
						found.add(new Found(pos.immutable(), match, distSq));
					}
				}
			}
		}

		found.sort((a, b) -> Double.compare(a.distSq(), b.distSq()));

		for (int i = 0; i < found.size() && i < MAX_BLOCK_WAYPOINTS; i++) {
			Found f = found.get(i);
			String label = Component.translatable(f.target().labelKey()).getString();
			out.add(Waypoint.ofBlock(f.pos(), label, i == 0 ? NEAREST_BLOCK_COLOR : BLOCK_COLOR));
		}
	}

	private static void scanEntities(ClientLevel level, LocalPlayer player, List<Waypoint> out) {
		if (ChestWaypointsConfig.getEntityCount() == 0) {
			return;
		}

		double px = player.getX();
		double py = player.getY();
		double pz = player.getZ();
		int range = ChestWaypointsConfig.getRange();
		double maxDistSq = (double) range * range;

		record Found(Entity entity, Identifier typeId, double distSq) { }
		List<Found> found = new ArrayList<>();

		for (Entity entity : level.entitiesForRendering()) {
			if (entity == player || entity.isRemoved()) {
				continue;
			}

			Identifier typeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());

			if (!ChestWaypointsConfig.isEntityEnabled(typeId)) {
				continue;
			}

			double ddx = entity.getX() - px;
			double ddy = entity.getY() - py;
			double ddz = entity.getZ() - pz;
			double distSq = ddx * ddx + ddy * ddy + ddz * ddz;

			if (distSq <= maxDistSq) {
				found.add(new Found(entity, typeId, distSq));
			}
		}

		found.sort((a, b) -> Double.compare(a.distSq(), b.distSq()));

		for (int i = 0; i < found.size() && i < MAX_ENTITY_WAYPOINTS; i++) {
			Found f = found.get(i);
			out.add(Waypoint.ofEntity(f.entity(), EntityNames.displayName(f.typeId()), ENTITY_COLOR));
		}
	}

	// ---------------------------------------------------------------- rendering

	private static void renderBeams(LevelRenderContext context) {
		List<Waypoint> current = waypoints;

		if (!ChestWaypointsConfig.isEnabled() || current.isEmpty()) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.translate(-camera.x, -camera.y, -camera.z);

		for (Waypoint waypoint : current) {
			if (!waypoint.isValid()) {
				continue; // entity was removed since the last scan
			}

			double cx = waypoint.x();
			double cz = waypoint.z();
			double bottom = waypoint.y();
			double dist = Math.sqrt(camera.distanceToSqr(cx, bottom, cz));

			// Widen the beam with distance so it stays easy to spot from far away.
			double half = 0.15 + Math.min(dist * 0.006, 0.9);
			// Starts at the bottom of the block (or the entity's feet) and goes straight up.
			double top = bottom + BEAM_HEIGHT;

			AABB inner = new AABB(cx - half, bottom, cz - half, cx + half, top, cz + half);
			AABB outer = new AABB(cx - half * 1.8, bottom, cz - half * 1.8, cx + half * 1.8, top, cz + half * 1.8);
			int innerColor = withAlpha(waypoint.color, 0.75f);
			int outerColor = withAlpha(waypoint.color, 0.22f);

			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.debugFilledBox(),
					(pose, buffer) -> {
						drawFilledBox(pose, buffer, inner, innerColor);
						drawFilledBox(pose, buffer, outer, outerColor);
					});
		}

		poseStack.popPose();
	}

	private static void renderLabels(LevelRenderContext context) {
		List<Waypoint> current = waypoints;

		if (!ChestWaypointsConfig.isEnabled() || current.isEmpty()) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;

		for (Waypoint waypoint : current) {
			if (!waypoint.isValid()) {
				continue;
			}

			Vec3 labelPos = new Vec3(waypoint.x(), waypoint.y() + waypoint.labelHeight(), waypoint.z());
			long metres = Math.round(Math.sqrt(camera.distanceToSqr(labelPos)));
			Gizmos.billboardText(waypoint.label + "  " + metres + "m", labelPos,
					TextGizmo.Style.forColorAndCentered(waypoint.color));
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
}
