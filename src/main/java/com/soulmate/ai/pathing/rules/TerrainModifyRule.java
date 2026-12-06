package com.soulmate.ai.pathing.rules;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.pathing.PathCosts;
import com.soulmate.ai.pathing.TerrainAnalyzer;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.CellType;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.api.pathing.MovementRule;
import com.soulmate.api.pathing.PathCapabilities;
import com.soulmate.api.pathing.TerrainView;
import net.minecraft.resources.Identifier;

/**
 * Generates terrain-modifying transitions: PLACE_BRIDGE, canopy-aware PILLAR_UP,
 * BREAK_WALK (tunnel, step-up, overhang), and safe vertical DESCEND_BREAK.
 */
public final class TerrainModifyRule implements MovementRule {
	public static final Identifier ID = SoulMateMod.id("move_terrain_modify");

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 50; }

	@Override
	public void generate(MovementContext ctx, NeighborConsumer out) {
		TerrainView terrain = ctx.terrain();
		PathCapabilities caps = ctx.caps();
		int x = ctx.x(), y = ctx.y(), z = ctx.z();
		CellType currentFloor = ctx.currentFloor();

		// 1. Cardinal PLACE_BRIDGE & BREAK_WALK
		for (int i = 0; i < 4; i++) {
			int nx = x + TerrainAnalyzer.CARDINAL_DX[i];
			int nz = z + TerrainAnalyzer.CARDINAL_DZ[i];
			if (!terrain.isLoaded(nx, y, nz)) {
				continue;
			}
			CellType targetFeet = terrain.cellAt(nx, y, nz);
			CellType targetHead = terrain.cellAt(nx, y + 1, nz);
			CellType targetFloor = terrain.cellAt(nx, y - 1, nz);

			if (ctx.remainingPlaceBlocks() > 0
					&& currentFloor == CellType.SOLID
					&& targetFeet == CellType.AIR
					&& targetHead == CellType.AIR
					&& (targetFloor == CellType.AIR || targetFloor == CellType.WATER || targetFloor == CellType.HAZARD)) {
				out.accept(
						MoveStep.withInteract(nx, y, nz, MoveStep.Kind.PLACE_BRIDGE, new BlockPos3i(nx, y - 1, nz)),
						PathCosts.PLACE_BRIDGE + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
			}

			if (caps.canBreakBlocks()) {
				tryBreakThrough(terrain, x, y, z, nx, nz, targetFeet, targetHead, targetFloor, out);
			}
		}

		// 2. PILLAR_UP (canopy-aware: breaks soft overhead leaves at y+2 if needed)
		if (ctx.remainingPlaceBlocks() > 0
				&& currentFloor == CellType.SOLID
				&& ctx.currentFeet() == CellType.AIR
				&& terrain.cellAt(x, y + 1, z) == CellType.AIR
				&& (ctx.goalY() > y || hasAdjacentObstacle(terrain, x, y, z))) {
			CellType aboveHead = terrain.cellAt(x, y + 2, z);
			boolean clearAbove = aboveHead == CellType.AIR;
			double overheadCost = 0.0;
			BlockPos3i overheadTarget = null;
			if (!clearAbove && aboveHead == CellType.SOLID && caps.canBreakBlocks()) {
				double c = terrain.breakCostAt(x, y + 2, z);
				if (Double.isFinite(c) && c <= 3.0) {
					clearAbove = true;
					overheadCost = c;
					overheadTarget = new BlockPos3i(x, y + 2, z);
				}
			}
			if (clearAbove) {
				MoveStep step = overheadTarget != null
						? MoveStep.withTwoTargets(
								x, y + 1, z, MoveStep.Kind.PILLAR_UP, new BlockPos3i(x, y, z), overheadTarget)
						: MoveStep.withInteract(
								x, y + 1, z, MoveStep.Kind.PILLAR_UP, new BlockPos3i(x, y, z));
				out.accept(step, PathCosts.PILLAR_UP + overheadCost + TerrainAnalyzer.hazardPenalty(terrain, x, y + 1, z));
			}
		}

		// 3. DESCEND_BREAK (safe vertical dismantling of tall pillars/scaffolds with 0 fall damage)
		if (caps.canBreakBlocks()
				&& currentFloor == CellType.SOLID
				&& !ctx.standingOnPlacedBlock()
				&& terrain.isLoaded(x, y - 1, z)) {
			double floorBreakCost = terrain.breakCostAt(x, y - 1, z);
			if (Double.isFinite(floorBreakCost)) {
				int landingY = findSafeDescentLandingY(terrain, caps, x, y - 1, z);
				if (landingY != Integer.MIN_VALUE) {
					double base = floorBreakCost <= 0.5 ? 0.45 : PathCosts.DESCEND_BREAK_BASE;
					double dropExtra = PathCosts.DROP_PER_BLOCK * Math.max(0, (y - 1) - landingY);
					out.accept(
							MoveStep.withInteract(x, landingY, z, MoveStep.Kind.DESCEND_BREAK, new BlockPos3i(x, y - 1, z)),
							base + floorBreakCost + dropExtra + TerrainAnalyzer.hazardPenalty(terrain, x, landingY, z));
				}
			}
		}
	}

	private static void tryBreakThrough(
			TerrainView terrain, int x, int y, int z, int nx, int nz,
			CellType targetFeet, CellType targetHead, CellType targetFloor, NeighborConsumer out) {
		if (targetFloor == CellType.SOLID
				&& terrain.cellAt(nx, y + 2, nz) != CellType.HAZARD
				&& (targetFeet == CellType.SOLID || targetHead == CellType.SOLID)
				&& (targetFeet == CellType.SOLID || targetFeet.isFreelyPassable())
				&& (targetHead == CellType.SOLID || targetHead.isFreelyPassable())) {
			double sumBreak = 0.0, maxBreak = 0.0;
			BlockPos3i first = null, second = null;
			if (targetFeet == CellType.SOLID) {
				double c = terrain.breakCostAt(nx, y, nz);
				if (!Double.isFinite(c)) {
					sumBreak = Double.POSITIVE_INFINITY;
				} else {
					sumBreak += c;
					maxBreak = Math.max(maxBreak, c);
					first = new BlockPos3i(nx, y, nz);
				}
			}
			if (Double.isFinite(sumBreak) && targetHead == CellType.SOLID) {
				double c = terrain.breakCostAt(nx, y + 1, nz);
				if (!Double.isFinite(c)) {
					sumBreak = Double.POSITIVE_INFINITY;
				} else {
					sumBreak += c;
					maxBreak = Math.max(maxBreak, c);
					if (first == null) first = new BlockPos3i(nx, y + 1, nz);
					else second = new BlockPos3i(nx, y + 1, nz);
				}
			}
			if (Double.isFinite(sumBreak) && first != null) {
				double base = maxBreak <= 1.0 ? 1.5 : PathCosts.BREAK_WALK_BASE;
				out.accept(
						MoveStep.withTwoTargets(nx, y, nz, MoveStep.Kind.BREAK_WALK, first, second),
						base + sumBreak + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
			}
		}

		if (targetFeet == CellType.SOLID && terrain.cellAt(nx, y + 3, nz) != CellType.HAZARD) {
			CellType headAbove = terrain.cellAt(x, y + 2, z);
			CellType upFeet = terrain.cellAt(nx, y + 1, nz);
			CellType upHead = terrain.cellAt(nx, y + 2, nz);
			if ((headAbove.isFreelyPassable() || headAbove == CellType.SOLID)
					&& (upFeet == CellType.SOLID || upFeet.isFreelyPassable())
					&& (upHead == CellType.SOLID || upHead.isFreelyPassable())) {
				int solidCount = (headAbove == CellType.SOLID ? 1 : 0)
						+ (upFeet == CellType.SOLID ? 1 : 0)
						+ (upHead == CellType.SOLID ? 1 : 0);
				if (solidCount >= 1 && solidCount <= 2) {
					double cost = PathCosts.BREAK_WALK_BASE + PathCosts.STEP_UP;
					BlockPos3i first = null, second = null;
					if (headAbove == CellType.SOLID) {
						double c = terrain.breakCostAt(x, y + 2, z);
						if (!Double.isFinite(c)) cost = Double.POSITIVE_INFINITY;
						else { cost += c; first = new BlockPos3i(x, y + 2, z); }
					}
					if (Double.isFinite(cost) && upFeet == CellType.SOLID) {
						double c = terrain.breakCostAt(nx, y + 1, nz);
						if (!Double.isFinite(c)) cost = Double.POSITIVE_INFINITY;
						else { cost += c; if (first == null) first = new BlockPos3i(nx, y + 1, nz); else second = new BlockPos3i(nx, y + 1, nz); }
					}
					if (Double.isFinite(cost) && upHead == CellType.SOLID) {
						double c = terrain.breakCostAt(nx, y + 2, nz);
						if (!Double.isFinite(c)) cost = Double.POSITIVE_INFINITY;
						else { cost += c; if (first == null) first = new BlockPos3i(nx, y + 2, nz); else second = new BlockPos3i(nx, y + 2, nz); }
					}
					if (Double.isFinite(cost) && first != null) {
						out.accept(
								MoveStep.withTwoTargets(nx, y + 1, nz, MoveStep.Kind.BREAK_WALK, first, second),
								cost + TerrainAnalyzer.hazardPenalty(terrain, nx, y + 1, nz));
					}
				}
			}
		}
	}

	private static boolean hasAdjacentObstacle(TerrainView terrain, int x, int y, int z) {
		for (int i = 0; i < 4; i++) {
			CellType side = terrain.cellAt(x + TerrainAnalyzer.CARDINAL_DX[i], y, z + TerrainAnalyzer.CARDINAL_DZ[i]);
			if (side == CellType.SOLID || side == CellType.FENCE) {
				return true;
			}
		}
		return false;
	}

	private static int findSafeDescentLandingY(
			TerrainView terrain, PathCapabilities caps, int x, int brokenY, int z) {
		int maxDrop = Math.max(1, caps.maxDropHeight());
		for (int drop = 1; drop <= maxDrop; drop++) {
			int landY = (brokenY + 1) - drop;
			if (!terrain.isLoaded(x, landY, z) || !terrain.isLoaded(x, landY - 1, z)) {
				return Integer.MIN_VALUE;
			}
			if (landY < brokenY) {
				CellType mid = terrain.cellAt(x, landY, z);
				if (mid == CellType.HAZARD || mid == CellType.FENCE) return Integer.MIN_VALUE;
				if (mid == CellType.WATER) return landY;
				if (!mid.isFreelyPassable()) return Integer.MIN_VALUE;
			}
			CellType below = terrain.cellAt(x, landY - 1, z);
			if (below == CellType.HAZARD || below == CellType.FENCE) return Integer.MIN_VALUE;
			if (below == CellType.WATER) return landY - 1;
			if (below == CellType.SOLID) return landY;
		}
		return Integer.MIN_VALUE;
	}
}
