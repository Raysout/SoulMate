package com.soulmate.ai.pathing;

import com.soulmate.ai.pathing.rules.DoorAndGateRule;
import com.soulmate.ai.pathing.rules.FluidAndClimbRule;
import com.soulmate.ai.pathing.rules.TerrainModifyRule;
import com.soulmate.ai.pathing.rules.VerticalParkourRule;
import com.soulmate.ai.pathing.rules.WalkAndDiagonalRule;
import com.soulmate.api.pathing.CellType;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.api.pathing.MovementRule;
import com.soulmate.api.pathing.PathCapabilities;
import com.soulmate.api.pathing.TerrainView;
import com.soulmate.registry.SoulMateRegistriesImpl;

/**
 * Pure-Java 3D terrain transition orchestrator delegating to registered {@link MovementRule} strategies.
 * Falls back automatically to the 5 built-in core rules in standalone pure-Java unit tests.
 */
public final class TerrainAnalyzer {
	public static final int[] CARDINAL_DX = {1, -1, 0, 0};
	public static final int[] CARDINAL_DZ = {0, 0, 1, -1};

	private static final MovementRule[] DEFAULT_RULES = {
			new WalkAndDiagonalRule(),
			new VerticalParkourRule(),
			new FluidAndClimbRule(),
			new DoorAndGateRule(),
			new TerrainModifyRule()
	};

	@FunctionalInterface
	public interface NeighborConsumer extends MovementRule.NeighborConsumer {
		@Override
		void accept(MoveStep step, double moveCost);
	}

	private TerrainAnalyzer() {
	}

	public static void forEachNeighbor(
			TerrainView terrain,
			PathCapabilities caps,
			int x,
			int y,
			int z,
			int goalY,
			boolean standingOnPlacedBlock,
			int remainingPlaceBlocks,
			NeighborConsumer out) {
		MovementRule[] rules = resolveActiveRules();
		forEachNeighbor(terrain, caps, x, y, z, goalY, standingOnPlacedBlock, remainingPlaceBlocks, rules, out);
	}

	public static void forEachNeighbor(
			TerrainView terrain,
			PathCapabilities caps,
			int x,
			int y,
			int z,
			int goalY,
			boolean standingOnPlacedBlock,
			int remainingPlaceBlocks,
			MovementRule[] rules,
			MovementRule.NeighborConsumer out) {
		CellType currentFeet = terrain.cellAt(x, y, z);
		CellType currentFloor = standingOnPlacedBlock ? CellType.SOLID : terrain.cellAt(x, y - 1, z);
		MovementRule.MovementContext ctx = new MovementRule.MovementContext(
				terrain,
				caps,
				x, y, z,
				goalY,
				currentFeet,
				currentFloor,
				currentFeet == CellType.WATER,
				currentFeet == CellType.CLIMBABLE,
				standingOnPlacedBlock,
				remainingPlaceBlocks);
		for (int i = 0; i < rules.length; i++) {
			rules[i].generate(ctx, out);
		}
	}

	public static MovementRule[] resolveActiveRules() {
		MovementRule[] registered = SoulMateRegistriesImpl.instance().movementRules().orderedArray();
		return registered.length > 0 ? registered : DEFAULT_RULES;
	}

	public static boolean isClearHeadroom(TerrainView terrain, int x, int y, int z) {
		return terrain.cellAt(x, y, z).isFreelyPassable()
				&& terrain.cellAt(x, y + 1, z).isFreelyPassable();
	}

	public static double hazardPenalty(TerrainView terrain, int x, int y, int z) {
		for (int i = 0; i < 4; i++) {
			int ax = x + CARDINAL_DX[i];
			int az = z + CARDINAL_DZ[i];
			if (terrain.cellAt(ax, y, az) == CellType.HAZARD || terrain.cellAt(ax, y - 1, az) == CellType.HAZARD) {
				return PathCosts.HAZARD_ADJACENT_PENALTY;
			}
		}
		return 0.0;
	}
}
