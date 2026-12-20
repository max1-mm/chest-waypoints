package com.chestwaypoints.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import net.minecraft.resources.Identifier;

import net.fabricmc.loader.api.FabricLoader;

/** The player's settings. Saved to config/chestwaypoints.properties whenever they change. */
public final class ChestWaypointsConfig {
	public static final int MIN_RANGE = 16;
	public static final int MAX_RANGE = 256;
	public static final int RANGE_STEP = 16;
	public static final int DEFAULT_RANGE = 128;

	private static boolean enabled = true;
	private static int range = DEFAULT_RANGE;
	private static final Set<WaypointTarget> TARGETS = EnumSet.noneOf(WaypointTarget.class);
	/** Entity type ids (like minecraft:villager) the player picked in the menu. Empty by default. */
	private static final Set<Identifier> ENTITIES = new HashSet<>();

	static {
		setDefaultTargets();
	}

	private ChestWaypointsConfig() {
	}

	public static boolean isEnabled() {
		return enabled;
	}

	public static void setEnabled(boolean value) {
		enabled = value;
		save();
	}

	/** Detection range in blocks. */
	public static int getRange() {
		return range;
	}

	public static void setRange(int value) {
		range = clampRange(value);
		save();
	}

	public static boolean isTargetEnabled(WaypointTarget target) {
		return TARGETS.contains(target);
	}

	public static void setTargetEnabled(WaypointTarget target, boolean value) {
		if (value) {
			TARGETS.add(target);
		} else {
			TARGETS.remove(target);
		}

		save();
	}

	public static boolean isEntityEnabled(Identifier entityType) {
		return ENTITIES.contains(entityType);
	}

	public static void setEntityEnabled(Identifier entityType, boolean value) {
		if (value) {
			ENTITIES.add(entityType);
		} else {
			ENTITIES.remove(entityType);
		}

		save();
	}

	public static int getEntityCount() {
		return ENTITIES.size();
	}

	private static int clampRange(int value) {
		return Math.max(MIN_RANGE, Math.min(MAX_RANGE, value));
	}

	private static void setDefaultTargets() {
		TARGETS.clear();

		for (WaypointTarget target : WaypointTarget.values()) {
			if (target.enabledByDefault()) {
				TARGETS.add(target);
			}
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(ChestWaypointsClient.MOD_ID + ".properties");
	}

	public static void load() {
		Path file = file();

		if (!Files.exists(file)) {
			return;
		}

		Properties props = new Properties();

		try (InputStream in = Files.newInputStream(file)) {
			props.load(in);
		} catch (IOException e) {
			return; // keep the defaults
		}

		enabled = Boolean.parseBoolean(props.getProperty("enabled", "true"));

		try {
			range = clampRange(Integer.parseInt(props.getProperty("range", Integer.toString(DEFAULT_RANGE)).trim()));
		} catch (NumberFormatException e) {
			range = DEFAULT_RANGE;
		}

		TARGETS.clear();

		for (WaypointTarget target : WaypointTarget.values()) {
			String fallback = Boolean.toString(target.enabledByDefault());

			if (Boolean.parseBoolean(props.getProperty("target." + target.id(), fallback))) {
				TARGETS.add(target);
			}
		}

		ENTITIES.clear();

		for (String part : props.getProperty("entities", "").split(",")) {
			String trimmed = part.trim();

			if (trimmed.isEmpty()) {
				continue;
			}

			Identifier id = Identifier.tryParse(trimmed);

			if (id != null) {
				ENTITIES.add(id);
			}
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty("enabled", Boolean.toString(enabled));
		props.setProperty("range", Integer.toString(range));

		for (WaypointTarget target : WaypointTarget.values()) {
			props.setProperty("target." + target.id(), Boolean.toString(TARGETS.contains(target)));
		}

		List<String> entityIds = new ArrayList<>();

		for (Identifier id : ENTITIES) {
			entityIds.add(id.toString());
		}

		Collections.sort(entityIds);
		props.setProperty("entities", String.join(",", entityIds));

		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Chest Waypoints - change these in-game with the keybind menu");
		} catch (IOException ignored) {
			// Not fatal; the settings just won't persist.
		}
	}
}
