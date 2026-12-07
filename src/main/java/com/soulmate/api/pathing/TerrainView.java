package com.soulmate.api.pathing;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Optional;

/**
 * Pure-Java world terrain abstraction for the 3D A* pathfinder.
 * Decouples A* completely from Minecraft's {@code ServerLevel} so every obstacle scenario can be unit-tested in milliseconds.
 */
public interface TerrainView {
	CellType cellAt(int x, int y, int z);

	boolean isLoaded(int x, int y, int z);

	/**
	 * Extra movement cost to break the block at {@code (x, y, z)} to clear a path.
	 * Return {@link Double#POSITIVE_INFINITY} if the block is unbreakable, protected, or cannot be harvested.
	 */
	double breakCostAt(int x, int y, int z);

	/**
	 * Locates a reachable redstone activator (button or lever) near an {@link CellType#IRON_DOOR} at {@code (doorX, doorY, doorZ)}.
	 */
	Optional<BlockPos3i> findDoorActivator(int doorX, int doorY, int doorZ);

	/**
	 * Optional line-of-sight check from eye height at {@code (fromX, fromY, fromZ)} to {@code (targetX, targetY, targetZ)}.
	 */
	default boolean hasLineOfSight(
			int fromX, int fromY, int fromZ,
			int targetX, int targetY, int targetZ,
			boolean allowThroughLeaves) {
		return true;
	}

	/**
	 * Optional dynamic extra movement cost for a cell (e.g. recent stall failure heatmap or live threat zone).
	 */
	default double extraPenaltyAt(int x, int y, int z) {
		return 0.0;
	}
}
