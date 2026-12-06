package com.soulmate.api.pathing;

import net.minecraft.resources.Identifier;

/**
 * Pure-Java pluggable transition rule for SoulMate's 3D A* pathfinder.
 * Both core locomotion and third-party addons register rules through {@code SoulMateRegistries.movementRules()}.
 */
public interface MovementRule {
	Identifier id();

	/**
	 * Lower values execute earlier during neighbor expansion.
	 */
	default int priority() {
		return 100;
	}

	void generate(MovementContext ctx, NeighborConsumer out);

	@FunctionalInterface
	interface NeighborConsumer {
		void accept(MoveStep step, double moveCost);
	}

	record MovementContext(
			TerrainView terrain,
			PathCapabilities caps,
			int x,
			int y,
			int z,
			int goalY,
			CellType currentFeet,
			CellType currentFloor,
			boolean inWater,
			boolean onClimbable,
			boolean standingOnPlacedBlock,
			int remainingPlaceBlocks) {
	}
}
