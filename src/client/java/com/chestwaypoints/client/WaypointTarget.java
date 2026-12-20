package com.chestwaypoints.client;

import java.util.function.Predicate;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;

/** The kinds of blocks a waypoint can be shown for. Add a new entry here to support another block. */
public enum WaypointTarget {
	CHEST("chest", true, be -> be.getBlockState().is(Blocks.CHEST)),
	TRAPPED_CHEST("trapped_chest", true, be -> be.getBlockState().is(Blocks.TRAPPED_CHEST)),
	ENDER_CHEST("ender_chest", false, be -> be.getBlockState().is(Blocks.ENDER_CHEST)),
	BARREL("barrel", false, be -> be.getBlockState().is(Blocks.BARREL)),
	SHULKER_BOX("shulker_box", false, be -> be instanceof ShulkerBoxBlockEntity);

	private final String id;
	private final boolean enabledByDefault;
	private final Predicate<BlockEntity> matcher;

	WaypointTarget(String id, boolean enabledByDefault, Predicate<BlockEntity> matcher) {
		this.id = id;
		this.enabledByDefault = enabledByDefault;
		this.matcher = matcher;
	}

	/** Used for the config file and for translation keys. */
	public String id() {
		return id;
	}

	public boolean enabledByDefault() {
		return enabledByDefault;
	}

	public boolean matches(BlockEntity blockEntity) {
		return matcher.test(blockEntity);
	}

	/** Lang key for the singular name shown in the world, e.g. "label.chestwaypoints.chest". */
	public String labelKey() {
		return "label." + ChestWaypointsClient.MOD_ID + "." + id;
	}

	/** Lang key for the menu name, e.g. "target.chestwaypoints.chest". */
	public String translationKey() {
		return "target." + ChestWaypointsClient.MOD_ID + "." + id;
	}
}
