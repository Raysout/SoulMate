package com.soulmate.api.tactical;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;

/**
 * Snapshot passed to {@link TacticalAdvisor} implementations when navigation encounters a tactical obstacle
 * (such as an elevated target out of reach without scaffolding blocks, or needing a safe descent).
 */
public record TacticalContext(
		CompanionView companion,
		BlockPos3i goalTarget,
		int availablePlaceBlocks,
		boolean standingOnOwnScaffold,
		long gameTime) {
}
