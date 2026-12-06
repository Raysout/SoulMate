package com.soulmate.ai.pathing;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.CellType;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.api.pathing.PathCapabilities;
import com.soulmate.api.pathing.TerrainView;

import java.util.Optional;

/**
 * Pure-Java 3D terrain analyzer generating all legal, safe {@link MoveStep} transitions from a voxel {@code (x, y, z)}.
 * Enforces 2-block humanoid clearance, corner-clipping prevention, fall-damage limits, hazard avoidance,
 * door/gate/redstone interaction, bridging, pillaring, and obstacle breaking.
 */
public final class TerrainAnalyzer {
	private static final int[] CARDINAL_DX = {1, -1, 0, 0};
	private static final int[] CARDINAL_DZ = {0, 0, 1, -1};
	private static final int[] DIAG_DX = {1, 1, -1, -1};
	private static final int[] DIAG_DZ = {1, -1, 1, -1};

	@FunctionalInterface
	public interface NeighborConsumer {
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

		CellType currentFeet = terrain.cellAt(x, y, z);
		CellType currentFloor = standingOnPlacedBlock ? CellType.SOLID : terrain.cellAt(x, y - 1, z);
		boolean inWater = currentFeet == CellType.WATER;
		boolean onClimbable = currentFeet == CellType.CLIMBABLE;

		// 1. Cardinal moves: walk, step up, drop down, jump gap, swim, doors/gates, bridge, break
		for (int i = 0; i < 4; i++) {
			int dx = CARDINAL_DX[i];
			int dz = CARDINAL_DZ[i];
			int nx = x + dx;
			int nz = z + dz;
			if (!terrain.isLoaded(nx, y, nz)) {
				continue;
			}
			evaluateCardinal(terrain, caps, x, y, z, dx, dz, inWater, currentFloor, remainingPlaceBlocks, out);
		}

		// 2. Diagonal moves (strict corner clearance: never clip through diagonal walls)
		for (int i = 0; i < 4; i++) {
			int dx = DIAG_DX[i];
			int dz = DIAG_DZ[i];
			int nx = x + dx;
			int nz = z + dz;
			if (!terrain.isLoaded(nx, y, nz)) {
				continue;
			}
			evaluateDiagonal(terrain, x, y, z, dx, dz, out);
		}

		// 3. Climbable vertical movement (ladders / vines)
		if (onClimbable || terrain.cellAt(x, y + 1, z) == CellType.CLIMBABLE) {
			if (isClearHeadroom(terrain, x, y + 1, z)) {
				out.accept(MoveStep.simple(x, y + 1, z, MoveStep.Kind.CLIMB), PathCosts.CLIMB);
			}
		}
		if (terrain.cellAt(x, y - 1, z) == CellType.CLIMBABLE && isClearHeadroom(terrain, x, y - 1, z)) {
			out.accept(MoveStep.simple(x, y - 1, z, MoveStep.Kind.CLIMB), PathCosts.CLIMB);
		}

		// 4. Pillar up (place block beneath feet to climb ledges, pits, or through tree canopies)
		if (remainingPlaceBlocks > 0
				&& currentFloor == CellType.SOLID
				&& currentFeet == CellType.AIR
				&& terrain.cellAt(x, y + 1, z) == CellType.AIR
				&& (goalY > y || hasAdjacentObstacle(terrain, x, y, z))) {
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
				out.accept(step, PathCosts.PILLAR_UP + overheadCost + hazardPenalty(terrain, x, y + 1, z));
			}
		}

		// 5. Safe vertical descent (break block directly beneath feet to descend tall pillars/cliffs with 0 fall damage)
		if (caps.canBreakBlocks()
				&& currentFloor == CellType.SOLID
				&& !standingOnPlacedBlock
				&& terrain.isLoaded(x, y - 1, z)) {
			double floorBreakCost = terrain.breakCostAt(x, y - 1, z);
			if (Double.isFinite(floorBreakCost)) {
				int landingY = findSafeDescentLandingY(terrain, caps, x, y - 1, z);
				if (landingY != Integer.MIN_VALUE) {
					// Own scaffold blocks (breakCost <= 0.5) are cheap to dismantle so the companion cleans up its pillar
					double base = floorBreakCost <= 0.5 ? 0.45 : PathCosts.DESCEND_BREAK_BASE;
					double dropExtra = PathCosts.DROP_PER_BLOCK * Math.max(0, (y - 1) - landingY);
					out.accept(
							MoveStep.withInteract(x, landingY, z, MoveStep.Kind.DESCEND_BREAK, new BlockPos3i(x, y - 1, z)),
							base + floorBreakCost + dropExtra + hazardPenalty(terrain, x, landingY, z));
				}
			}
		}
	}

	private static void evaluateCardinal(
			TerrainView terrain,
			PathCapabilities caps,
			int x,
			int y,
			int z,
			int dx,
			int dz,
			boolean inWater,
			CellType currentFloor,
			int remainingPlaceBlocks,
			NeighborConsumer out) {
		int nx = x + dx;
		int nz = z + dz;
		CellType targetFeet = terrain.cellAt(nx, y, nz);
		CellType targetHead = terrain.cellAt(nx, y + 1, nz);
		CellType targetFloor = terrain.cellAt(nx, y - 1, nz);

		// A. Level WALK
		if (targetFeet.isFreelyPassable() && targetHead.isFreelyPassable() && targetFloor.isSolidFloor()) {
			out.accept(
					MoveStep.simple(nx, y, nz, MoveStep.Kind.WALK),
					PathCosts.WALK + hazardPenalty(terrain, nx, y, nz));
			return;
		}

		// B. SWIM across water (or step out of water onto shore y+1)
		if (targetFeet == CellType.WATER && (targetHead.isFreelyPassable() || targetHead == CellType.WATER)) {
			out.accept(
					MoveStep.simple(nx, y, nz, MoveStep.Kind.SWIM),
					PathCosts.SWIM + hazardPenalty(terrain, nx, y, nz));
			return;
		}
		if (inWater && targetFeet.isSolidFloor() && isClearHeadroom(terrain, nx, y + 1, nz)
				&& terrain.cellAt(x, y + 2, z).isFreelyPassable()) {
			out.accept(
					MoveStep.simple(nx, y + 1, nz, MoveStep.Kind.SWIM),
					PathCosts.SWIM + hazardPenalty(terrain, nx, y + 1, nz));
			return;
		}

		// C. Doors & Fence Gates (open, walk through, close behind)
		if (tryDoorOrGate(terrain, caps, nx, y, nz, targetFeet, targetHead, targetFloor, out)) {
			return;
		}

		// D. STEP_UP (+1 ledge)
		if (targetFeet == CellType.SOLID
				&& terrain.cellAt(x, y + 2, z).isFreelyPassable()
				&& isClearHeadroom(terrain, nx, y + 1, nz)) {
			out.accept(
					MoveStep.simple(nx, y + 1, nz, MoveStep.Kind.STEP_UP),
					PathCosts.STEP_UP + hazardPenalty(terrain, nx, y + 1, nz));
		}

		// E. DROP_DOWN (1..maxDropHeight, zero fall damage, safe landing)
		if (targetFeet.isFreelyPassable() && targetHead.isFreelyPassable() && !targetFloor.isSolidFloor()
				&& targetFloor != CellType.FENCE && targetFloor != CellType.HAZARD) {
			boolean onOwnScaffold = currentFloor == CellType.SOLID && terrain.breakCostAt(x, y - 1, z) <= 0.5;
			tryDropDown(terrain, caps, nx, y, nz, onOwnScaffold, out);
		}

		// F. JUMP_GAP (1-block or 2-block safe air/water gap jump, landing at y or y-1; NEVER jump over lava/HAZARD!)
		if (currentFloor == CellType.SOLID
				&& targetFeet.isFreelyPassable()
				&& targetHead.isFreelyPassable()
				&& targetFloor != CellType.SOLID
				&& targetFloor != CellType.FENCE
				&& targetFloor != CellType.HAZARD
				&& terrain.cellAt(x, y + 2, z).isFreelyPassable()
				&& terrain.cellAt(nx, y + 2, nz).isFreelyPassable()) {
			// 1-block gap (landing at distance 2, same level y or 1 block lower y-1)
			int lx1 = x + dx * 2;
			int lz1 = z + dz * 2;
			if (tryJumpLanding(terrain, lx1, y, lz1, PathCosts.JUMP_GAP, out)
					|| tryJumpLanding(terrain, lx1, y - 1, lz1, PathCosts.JUMP_GAP + 0.3, out)) {
				// 1-block landing found
			} else if (terrain.isLoaded(lx1, y, lz1)
					&& isClearHeadroom(terrain, lx1, y, lz1)
					&& terrain.cellAt(lx1, y + 2, lz1).isFreelyPassable()
					&& terrain.cellAt(lx1, y - 1, lz1) != CellType.SOLID
					&& terrain.cellAt(lx1, y - 1, lz1) != CellType.FENCE
					&& terrain.cellAt(lx1, y - 1, lz1) != CellType.HAZARD) {
				// 2-block wide parkour jump across treetops/ravines (landing at distance 3, level y or y-1)
				int lx2 = x + dx * 3;
				int lz2 = z + dz * 3;
				if (!tryJumpLanding(terrain, lx2, y, lz2, PathCosts.JUMP_GAP_WIDE, out)) {
					tryJumpLanding(terrain, lx2, y - 1, lz2, PathCosts.JUMP_GAP_WIDE + 0.3, out);
				}
			}
		}

		// G. PLACE_BRIDGE (place block at (nx, y-1, nz) over air/water/lava when supported by currentFloor)
		if (remainingPlaceBlocks > 0
				&& currentFloor == CellType.SOLID
				&& targetFeet == CellType.AIR
				&& targetHead == CellType.AIR
				&& (targetFloor == CellType.AIR || targetFloor == CellType.WATER || targetFloor == CellType.HAZARD)) {
			out.accept(
					MoveStep.withInteract(nx, y, nz, MoveStep.Kind.PLACE_BRIDGE, new BlockPos3i(nx, y - 1, nz)),
					PathCosts.PLACE_BRIDGE + hazardPenalty(terrain, nx, y, nz));
		}

		// H. BREAK_WALK (dig through breakable terrain when no cheaper walk-around exists)
		if (caps.canBreakBlocks()) {
			tryBreakThrough(terrain, x, y, z, nx, nz, targetFeet, targetHead, targetFloor, out);
		}
	}

	private static boolean tryDoorOrGate(
			TerrainView terrain,
			PathCapabilities caps,
			int nx,
			int y,
			int nz,
			CellType targetFeet,
			CellType targetHead,
			CellType targetFloor,
			NeighborConsumer out) {
		if (!targetFloor.isSolidFloor()) {
			return false;
		}
		if (targetFeet == CellType.WOODEN_DOOR && caps.canOpenDoors()
				&& (targetHead == CellType.WOODEN_DOOR || targetHead.isFreelyPassable())) {
			out.accept(
					MoveStep.withInteract(nx, y, nz, MoveStep.Kind.OPEN_DOOR, new BlockPos3i(nx, y, nz)),
					PathCosts.OPEN_DOOR + hazardPenalty(terrain, nx, y, nz));
			return true;
		}
		if (targetFeet == CellType.FENCE_GATE && caps.canOpenFenceGates() && targetHead.isFreelyPassable()) {
			out.accept(
					MoveStep.withInteract(nx, y, nz, MoveStep.Kind.OPEN_GATE, new BlockPos3i(nx, y, nz)),
					PathCosts.OPEN_GATE + hazardPenalty(terrain, nx, y, nz));
			return true;
		}
		if (targetFeet == CellType.IRON_DOOR && caps.canUseRedstoneActivators()
				&& (targetHead == CellType.IRON_DOOR || targetHead.isFreelyPassable())) {
			Optional<BlockPos3i> activator = terrain.findDoorActivator(nx, y, nz);
			if (activator.isPresent()) {
				out.accept(
						MoveStep.withTwoTargets(
								nx, y, nz,
								MoveStep.Kind.ACTIVATE_DOOR,
								activator.get(),
								new BlockPos3i(nx, y, nz)),
						PathCosts.ACTIVATE_DOOR + hazardPenalty(terrain, nx, y, nz));
				return true;
			}
		}
		return false;
	}

	private static void tryDropDown(
			TerrainView terrain,
			PathCapabilities caps,
			int nx,
			int y,
			int nz,
			boolean onOwnScaffold,
			NeighborConsumer out) {
		int maxDrop = Math.max(1, caps.maxDropHeight());
		for (int drop = 1; drop <= maxDrop; drop++) {
			int landY = y - drop;
			CellType landFeet = terrain.cellAt(nx, landY, nz);
			if (landFeet == CellType.HAZARD || landFeet == CellType.FENCE) {
				return;
			}
			if (landFeet == CellType.WATER) {
				out.accept(
						MoveStep.simple(nx, landY, nz, MoveStep.Kind.SWIM),
						PathCosts.SWIM + PathCosts.DROP_PER_BLOCK * drop);
				return;
			}
			if (!landFeet.isFreelyPassable()) {
				return;
			}
			CellType below = terrain.cellAt(nx, landY - 1, nz);
			if (below == CellType.HAZARD || below == CellType.FENCE) {
				return;
			}
			if (below == CellType.SOLID) {
				double abandonScaffoldPenalty = onOwnScaffold ? 1.25 * drop : 0.0;
				double cost = PathCosts.DROP_BASE + PathCosts.DROP_PER_BLOCK * drop
						+ abandonScaffoldPenalty + hazardPenalty(terrain, nx, landY, nz);
				out.accept(MoveStep.simple(nx, landY, nz, MoveStep.Kind.DROP_DOWN), cost);
				return;
			}
		}
	}

	private static void tryBreakThrough(
			TerrainView terrain,
			int x,
			int y,
			int z,
			int nx,
			int nz,
			CellType targetFeet,
			CellType targetHead,
			CellType targetFloor,
			NeighborConsumer out) {
		// Level tunnel break (1 or 2 blocks tall)
		if (targetFloor == CellType.SOLID
				&& terrain.cellAt(nx, y + 2, nz) != CellType.HAZARD
				&& (targetFeet == CellType.SOLID || targetHead == CellType.SOLID)
				&& (targetFeet == CellType.SOLID || targetFeet.isFreelyPassable())
				&& (targetHead == CellType.SOLID || targetHead.isFreelyPassable())) {
			double sumBreak = 0.0;
			double maxBreak = 0.0;
			BlockPos3i first = null;
			BlockPos3i second = null;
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
					if (first == null) {
						first = new BlockPos3i(nx, y + 1, nz);
					} else {
						second = new BlockPos3i(nx, y + 1, nz);
					}
				}
			}
			if (Double.isFinite(sumBreak) && first != null) {
				// Soft foliage (leaves, breakCost <= 1.0) is cheap to clear; solid stone/dirt keeps high BREAK_WALK_BASE
				double base = maxBreak <= 1.0 ? 1.5 : PathCosts.BREAK_WALK_BASE;
				out.accept(
						MoveStep.withTwoTargets(nx, y, nz, MoveStep.Kind.BREAK_WALK, first, second),
						base + sumBreak + hazardPenalty(terrain, nx, y, nz));
			}
		}

		// Step-up break (digging stairs UP out of a cave/pit, including clearing a breakable overhang at (x, y+2, z))
		if (targetFeet == CellType.SOLID && terrain.cellAt(nx, y + 3, nz) != CellType.HAZARD) {
			CellType headAbove = terrain.cellAt(x, y + 2, z);
			CellType upFeet = terrain.cellAt(nx, y + 1, nz);
			CellType upHead = terrain.cellAt(nx, y + 2, nz);
			boolean headClearOrBreakable = headAbove.isFreelyPassable() || headAbove == CellType.SOLID;
			if (headClearOrBreakable
					&& (upFeet == CellType.SOLID || upFeet.isFreelyPassable())
					&& (upHead == CellType.SOLID || upHead.isFreelyPassable())) {
				int solidCount = (headAbove == CellType.SOLID ? 1 : 0)
						+ (upFeet == CellType.SOLID ? 1 : 0)
						+ (upHead == CellType.SOLID ? 1 : 0);
				if (solidCount >= 1 && solidCount <= 2) {
					double cost = PathCosts.BREAK_WALK_BASE + PathCosts.STEP_UP;
					BlockPos3i first = null;
					BlockPos3i second = null;
					if (headAbove == CellType.SOLID) {
						double c = terrain.breakCostAt(x, y + 2, z);
						if (!Double.isFinite(c)) {
							cost = Double.POSITIVE_INFINITY;
						} else {
							cost += c;
							first = new BlockPos3i(x, y + 2, z);
						}
					}
					if (Double.isFinite(cost) && upFeet == CellType.SOLID) {
						double c = terrain.breakCostAt(nx, y + 1, nz);
						if (!Double.isFinite(c)) {
							cost = Double.POSITIVE_INFINITY;
						} else {
							cost += c;
							if (first == null) {
								first = new BlockPos3i(nx, y + 1, nz);
							} else {
								second = new BlockPos3i(nx, y + 1, nz);
							}
						}
					}
					if (Double.isFinite(cost) && upHead == CellType.SOLID) {
						double c = terrain.breakCostAt(nx, y + 2, nz);
						if (!Double.isFinite(c)) {
							cost = Double.POSITIVE_INFINITY;
						} else {
							cost += c;
							if (first == null) {
								first = new BlockPos3i(nx, y + 2, nz);
							} else {
								second = new BlockPos3i(nx, y + 2, nz);
							}
						}
					}
					if (Double.isFinite(cost) && first != null) {
						out.accept(
								MoveStep.withTwoTargets(nx, y + 1, nz, MoveStep.Kind.BREAK_WALK, first, second),
								cost + hazardPenalty(terrain, nx, y + 1, nz));
					}
				}
			}
		}
	}

	private static void evaluateDiagonal(
			TerrainView terrain,
			int x,
			int y,
			int z,
			int dx,
			int dz,
			NeighborConsumer out) {
		int nx = x + dx;
		int nz = z + dz;
		if (!terrain.cellAt(nx, y - 1, nz).isSolidFloor()) {
			return;
		}
		if (!isClearHeadroom(terrain, nx, y, nz)) {
			return;
		}
		// Anti-corner-clipping: BOTH adjacent cardinal cells must be clear at feet & head!
		if (!isClearHeadroom(terrain, x + dx, y, z) || !isClearHeadroom(terrain, x, y, z + dz)) {
			return;
		}
		// Do not cut diagonally past a fence corner (1.5-block hitbox catches shoulders)
		if (terrain.cellAt(x + dx, y - 1, z) == CellType.FENCE || terrain.cellAt(x, y - 1, z + dz) == CellType.FENCE) {
			return;
		}
		out.accept(
				MoveStep.simple(nx, y, nz, MoveStep.Kind.DIAGONAL),
				PathCosts.DIAGONAL + hazardPenalty(terrain, nx, y, nz));
	}

	public static boolean isClearHeadroom(TerrainView terrain, int x, int y, int z) {
		return terrain.cellAt(x, y, z).isFreelyPassable()
				&& terrain.cellAt(x, y + 1, z).isFreelyPassable();
	}

	private static boolean tryJumpLanding(
			TerrainView terrain, int lx, int ly, int lz, double baseCost, NeighborConsumer out) {
		if (!terrain.isLoaded(lx, ly, lz)) {
			return false;
		}
		if (terrain.cellAt(lx, ly - 1, lz) != CellType.SOLID) {
			return false;
		}
		if (!isClearHeadroom(terrain, lx, ly, lz) || !terrain.cellAt(lx, ly + 2, lz).isFreelyPassable()) {
			return false;
		}
		out.accept(MoveStep.simple(lx, ly, lz, MoveStep.Kind.JUMP_GAP), baseCost + hazardPenalty(terrain, lx, ly, lz));
		return true;
	}

	private static boolean hasAdjacentObstacle(TerrainView terrain, int x, int y, int z) {
		for (int i = 0; i < 4; i++) {
			CellType side = terrain.cellAt(x + CARDINAL_DX[i], y, z + CARDINAL_DZ[i]);
			if (side == CellType.SOLID || side == CellType.FENCE) {
				return true;
			}
		}
		return false;
	}

	private static int findSafeDescentLandingY(
			TerrainView terrain, PathCapabilities caps, int x, int brokenY, int z) {
		int maxDrop = Math.max(1, caps.maxDropHeight());
		// Total drop from current feet (brokenY + 1) to landY must stay <= maxDrop (zero fall damage)
		for (int drop = 1; drop <= maxDrop; drop++) {
			int landY = (brokenY + 1) - drop;
			if (!terrain.isLoaded(x, landY, z) || !terrain.isLoaded(x, landY - 1, z)) {
				return Integer.MIN_VALUE;
			}
			if (landY < brokenY) {
				CellType mid = terrain.cellAt(x, landY, z);
				if (mid == CellType.HAZARD || mid == CellType.FENCE) {
					return Integer.MIN_VALUE;
				}
				if (mid == CellType.WATER) {
					return landY;
				}
				if (!mid.isFreelyPassable()) {
					return Integer.MIN_VALUE;
				}
			}
			CellType below = terrain.cellAt(x, landY - 1, z);
			if (below == CellType.HAZARD || below == CellType.FENCE) {
				return Integer.MIN_VALUE;
			}
			if (below == CellType.WATER) {
				return landY - 1;
			}
			if (below == CellType.SOLID) {
				return landY;
			}
		}
		return Integer.MIN_VALUE;
	}

	private static double hazardPenalty(TerrainView terrain, int x, int y, int z) {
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
