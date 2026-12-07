package com.soulmate.api.view;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Optional;

/**
 * World interaction primitives (breaking, harvesting, hunting, beds, and block checks).
 */
public interface WorldControl {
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
}
