package com.soulmate.ai.pathing.rules;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.pathing.PathCosts;
import com.soulmate.ai.pathing.TerrainAnalyzer;
import com.soulmate.api.pathing.CellType;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.api.pathing.MovementRule;
import com.soulmate.api.pathing.PathCapabilities;
import com.soulmate.api.pathing.TerrainView;
import net.minecraft.resources.Identifier;

/**
 * Generates STEP_UP (+1 ledge), safe DROP_DOWN (1..maxDropHeight with own-scaffold cleanup preference),
 * and 1-block / 2-block JUMP_GAP parkour transitions.
 */
public final class VerticalParkourRule implements MovementRule {
	public static final Identifier ID = SoulMateMod.id("move_vertical_parkour");

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 20; }

	@Override
	public void generate(MovementContext ctx, NeighborConsumer out) {
		TerrainView terrain = ctx.terrain();
		PathCapabilities caps = ctx.caps();
		int x = ctx.x(), y = ctx.y(), z = ctx.z();
		CellType currentFloor = ctx.currentFloor();
		boolean onOwnScaffold = currentFloor == CellType.SOLID && terrain.breakCostAt(x, y - 1, z) <= 0.5;
		boolean headClearAbove = terrain.cellAt(x, y + 2, z).isFreelyPassable();

		for (int i = 0; i < 4; i++) {
			int dx = TerrainAnalyzer.CARDINAL_DX[i];
			int dz = TerrainAnalyzer.CARDINAL_DZ[i];
			int nx = x + dx, nz = z + dz;
			if (!terrain.isLoaded(nx, y, nz)) {
				continue;
			}
			CellType targetFeet = terrain.cellAt(nx, y, nz);
			CellType targetHead = terrain.cellAt(nx, y + 1, nz);
			CellType targetFloor = terrain.cellAt(nx, y - 1, nz);

			// STEP_UP (+1 ledge) — dry-land only; water-to-shore exits are emitted as SWIM by FluidAndClimbRule
			// so CompanionSwimController drives the dedicated shore-exit launch instead of onGround()-gated steerStepUp!
			if (!ctx.inWater() && targetFeet == CellType.SOLID && headClearAbove
					&& TerrainAnalyzer.isClearHeadroom(terrain, nx, y + 1, nz)) {
				out.accept(
						MoveStep.simple(nx, y + 1, nz, MoveStep.Kind.STEP_UP),
						PathCosts.STEP_UP + TerrainAnalyzer.hazardPenalty(terrain, nx, y + 1, nz));
			}

			// DROP_DOWN (safe fall <= maxDropHeight)
			if (targetFeet.isFreelyPassable() && targetHead.isFreelyPassable()
					&& !targetFloor.isSolidFloor() && targetFloor != CellType.FENCE && targetFloor != CellType.HAZARD) {
				tryDropDown(terrain, caps, nx, y, nz, onOwnScaffold, out);
			}

			// JUMP_GAP (1-block or 2-block safe gap; never jumps over lava/HAZARD)
			if (currentFloor == CellType.SOLID
					&& targetFeet.isFreelyPassable()
					&& targetHead.isFreelyPassable()
					&& targetFloor != CellType.SOLID
					&& targetFloor != CellType.FENCE
					&& targetFloor != CellType.HAZARD
					&& headClearAbove
					&& terrain.cellAt(nx, y + 2, nz).isFreelyPassable()) {
				int lx1 = x + dx * 2, lz1 = z + dz * 2;
				if (!tryJumpLanding(terrain, lx1, y, lz1, PathCosts.JUMP_GAP, out)
						&& !tryJumpLanding(terrain, lx1, y - 1, lz1, PathCosts.JUMP_GAP + 0.3, out)) {
					if (terrain.isLoaded(lx1, y, lz1)
							&& TerrainAnalyzer.isClearHeadroom(terrain, lx1, y, lz1)
							&& terrain.cellAt(lx1, y + 2, lz1).isFreelyPassable()
							&& terrain.cellAt(lx1, y - 1, lz1) != CellType.SOLID
							&& terrain.cellAt(lx1, y - 1, lz1) != CellType.FENCE
							&& terrain.cellAt(lx1, y - 1, lz1) != CellType.HAZARD) {
						int lx2 = x + dx * 3, lz2 = z + dz * 3;
						if (!tryJumpLanding(terrain, lx2, y, lz2, PathCosts.JUMP_GAP_WIDE, out)) {
							tryJumpLanding(terrain, lx2, y - 1, lz2, PathCosts.JUMP_GAP_WIDE + 0.3, out);
						}
					}
				}
			}
		}
	}

	private static void tryDropDown(
			TerrainView terrain, PathCapabilities caps, int nx, int y, int nz,
			boolean onOwnScaffold, NeighborConsumer out) {
		int maxDrop = Math.max(1, caps.maxDropHeight());
		for (int drop = 1; drop <= maxDrop; drop++) {
			int landY = y - drop;
			CellType landFeet = terrain.cellAt(nx, landY, nz);
			if (landFeet == CellType.HAZARD || landFeet == CellType.FENCE) {
				return;
			}
			if (landFeet == CellType.WATER) {
				out.accept(MoveStep.simple(nx, landY, nz, MoveStep.Kind.SWIM),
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
						+ abandonScaffoldPenalty + TerrainAnalyzer.hazardPenalty(terrain, nx, landY, nz);
				out.accept(MoveStep.simple(nx, landY, nz, MoveStep.Kind.DROP_DOWN), cost);
				return;
			}
		}
	}

	private static boolean tryJumpLanding(
			TerrainView terrain, int lx, int ly, int lz, double baseCost, NeighborConsumer out) {
		if (!terrain.isLoaded(lx, ly, lz) || terrain.cellAt(lx, ly - 1, lz) != CellType.SOLID) {
			return false;
		}
		if (!TerrainAnalyzer.isClearHeadroom(terrain, lx, ly, lz) || !terrain.cellAt(lx, ly + 2, lz).isFreelyPassable()) {
			return false;
		}
		out.accept(MoveStep.simple(lx, ly, lz, MoveStep.Kind.JUMP_GAP),
				baseCost + TerrainAnalyzer.hazardPenalty(terrain, lx, ly, lz));
		return true;
	}
}
