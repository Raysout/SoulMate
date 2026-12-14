package com.soulmate.api.view;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Optional;

/**
 * World interaction primitives (breaking, harvesting, hunting, beds, and block checks).
 */
public interface WorldControl {
	WorldControl NOOP = new WorldControl() {
		@Override public boolean canHarvestBlock(int x, int y, int z) { return false; }
		@Override public float destroyProgressPerTick(int x, int y, int z) { return 0f; }
		@Override public void showBreakStage(int x, int y, int z, int stage) {}
		@Override public boolean breakBlockWithDrops(int x, int y, int z) { return false; }
		@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return false; }
		@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) { return false; }
		@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return false; }
		@Override public boolean huntWildFoodTarget(int entityId) { return false; }
	};

	boolean canHarvestBlock(int x, int y, int z);

	float destroyProgressPerTick(int x, int y, int z);

	void showBreakStage(int x, int y, int z, int stage);

	boolean breakBlockWithDrops(int x, int y, int z);

	boolean isBlockAirOrReplaceable(int x, int y, int z);

	boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves);

	boolean harvestRipeCropAndReplant(int x, int y, int z);

	boolean huntWildFoodTarget(int entityId);

	default Optional<BlockPos3i> findNearestFreeBed(int radius) {
		return Optional.empty();
	}

	/**
	 * Effective max radius (in blocks) for active frontier exploration, safely clamped by both
	 * {@code SoulMateConfig} and server {@code simulationDistance}. Returns {@code 0} when disabled.
	 */
	default int effectiveExploreRadius() {
		return 0;
	}

	/**
	 * Maximum duration (in ticks) an order may spend actively exploring before giving up and returning to the owner.
	 */
	default long maxExploreTicks() {
		return 1500L;
	}

	/**
	 * Whether the companion is currently outdoors under open sky (surface exploration vs cave corridor exploration).
	 */
	default boolean isUnderOpenSky() {
		return true;
	}

	/**
	 * Resolves a loaded, standable, hazard-free exploration waypoint at {@code (origin.x + offsetX, origin.z + offsetZ)},
	 * projected either onto the outdoor surface or onto an open underground cave floor.
	 */
	default Optional<BlockPos3i> resolveExploreWaypoint(
			BlockPos3i origin, int offsetX, int offsetZ, boolean preferUnderground) {
		return Optional.empty();
	}
}
