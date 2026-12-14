package com.soulmate.api.pathing;

/**
 * Capability profile controlling which obstacle-traversal maneuvers A* may plan.
 */
public record PathCapabilities(
		boolean canOpenDoors,
		boolean canOpenFenceGates,
		boolean canUseRedstoneActivators,
		boolean canBreakBlocks,
		int availablePlaceBlocks,
		int maxDropHeight,
		int maxExpandedNodes,
		int budgetPerStep) {

	public static final PathCapabilities FULL_DEFAULT = new PathCapabilities(
			true, true, true, true, 0, 3, 1200, 200);

	public static final PathCapabilities NON_DESTRUCTIVE = new PathCapabilities(
			true, true, true, false, 0, 3, 1000, 200);

	public PathCapabilities withPlaceBlocks(int count) {
		return new PathCapabilities(
				canOpenDoors, canOpenFenceGates, canUseRedstoneActivators, canBreakBlocks,
				Math.max(0, count), maxDropHeight, maxExpandedNodes, budgetPerStep);
	}

	public PathCapabilities withBreakBlocks(boolean allowBreak) {
		return new PathCapabilities(
				canOpenDoors, canOpenFenceGates, canUseRedstoneActivators, allowBreak,
				availablePlaceBlocks, maxDropHeight, maxExpandedNodes, budgetPerStep);
	}

	public PathCapabilities withBudget(int maxNodes, int perStep) {
		return new PathCapabilities(
				canOpenDoors, canOpenFenceGates, canUseRedstoneActivators, canBreakBlocks,
				availablePlaceBlocks, maxDropHeight, Math.max(64, maxNodes), Math.max(16, perStep));
	}

	public PathCapabilities withMaxDropHeight(int dropHeight) {
		return new PathCapabilities(
				canOpenDoors, canOpenFenceGates, canUseRedstoneActivators, canBreakBlocks,
				availablePlaceBlocks, Math.max(1, Math.min(9, dropHeight)), maxExpandedNodes, budgetPerStep);
	}
}
