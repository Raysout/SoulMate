package com.soulmate.ai.pathing.rules;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.pathing.PathCosts;
import com.soulmate.ai.pathing.TerrainAnalyzer;
import com.soulmate.api.pathing.CellType;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.api.pathing.MovementRule;
import com.soulmate.api.pathing.TerrainView;
import net.minecraft.resources.Identifier;

/**
 * Generates 3D SWIM transitions (cardinal, diagonal, dive down, rise up, and shore exit)
 * and CLIMB (ladders/vines up and down) transitions.
 */
public final class FluidAndClimbRule implements MovementRule {
	public static final Identifier ID = SoulMateMod.id("move_fluid_climb");
	private static final int[] DIAG_DX = {1, 1, -1, -1};
	private static final int[] DIAG_DZ = {1, -1, 1, -1};

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 30; }

	@Override
	public void generate(MovementContext ctx, NeighborConsumer out) {
		TerrainView terrain = ctx.terrain();
		int x = ctx.x(), y = ctx.y(), z = ctx.z();
		boolean inWater = ctx.inWater();

		// 1. Cardinal horizontal SWIM (into water, through water, or climbing out onto dry shore)
		for (int i = 0; i < 4; i++) {
			int nx = x + TerrainAnalyzer.CARDINAL_DX[i];
			int nz = z + TerrainAnalyzer.CARDINAL_DZ[i];
			if (!terrain.isLoaded(nx, y, nz)) {
				continue;
			}
			CellType targetFeet = terrain.cellAt(nx, y, nz);
			CellType targetHead = terrain.cellAt(nx, y + 1, nz);
			if (targetFeet == CellType.WATER
					&& (inWater || targetHead.isFreelyPassable() || targetHead == CellType.WATER)) {
				out.accept(
						MoveStep.simple(nx, y, nz, MoveStep.Kind.SWIM),
						PathCosts.SWIM + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
			} else if (inWater && targetFeet.isSolidFloor()
					&& TerrainAnalyzer.isClearHeadroom(terrain, nx, y + 1, nz)
					&& isWaterOrPassable(terrain.cellAt(x, y + 1, z))
					&& terrain.cellAt(x, y + 2, z).isFreelyPassable()) {
				out.accept(
						MoveStep.simple(nx, y + 1, nz, MoveStep.Kind.SWIM),
						PathCosts.SWIM + TerrainAnalyzer.hazardPenalty(terrain, nx, y + 1, nz));
			} else if (!inWater && targetFeet.isFreelyPassable() && targetHead.isFreelyPassable()
					&& !terrain.cellAt(nx, y - 1, nz).isSolidFloor()) {
				// Safe high-cliff plunge (4..10 blocks) into >= 2-deep water (0 fall damage; 1..3 block drops handled by VerticalParkourRule)
				for (int drop = 1; drop <= 10; drop++) {
					int wy = y - drop;
					if (!terrain.isLoaded(nx, wy, nz)) {
						break;
					}
					CellType cell = terrain.cellAt(nx, wy, nz);
					if (cell == CellType.WATER) {
						if (drop >= 4
								&& terrain.cellAt(nx, wy - 1, nz) == CellType.WATER
								&& terrain.cellAt(nx, wy + 1, nz).isFreelyPassable()) {
							out.accept(
									MoveStep.simple(nx, wy, nz, MoveStep.Kind.DROP_DOWN),
									PathCosts.DROP_BASE + drop * PathCosts.DROP_PER_BLOCK + PathCosts.SWIM * 0.5
											+ TerrainAnalyzer.hazardPenalty(terrain, nx, wy, nz));
						}
						break;
					}
					if (!cell.isFreelyPassable()) {
						break;
					}
				}
			}
		}

		// 2. Smooth diagonal & 3D vertical swimming (dive / resurface) while already in water
		if (inWater) {
			for (int i = 0; i < 4; i++) {
				int dx = DIAG_DX[i], dz = DIAG_DZ[i];
				int nx = x + dx, nz = z + dz;
				if (!terrain.isLoaded(nx, y, nz)) {
					continue;
				}
				if (terrain.cellAt(nx, y, nz) == CellType.WATER
						&& isWaterOrPassable(terrain.cellAt(x + dx, y, z))
						&& isWaterOrPassable(terrain.cellAt(x, y, z + dz))) {
					out.accept(
							MoveStep.simple(nx, y, nz, MoveStep.Kind.SWIM),
							PathCosts.SWIM * 1.41421356 + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
				}
			}

			if (terrain.isLoaded(x, y + 1, z) && terrain.cellAt(x, y + 1, z) == CellType.WATER) {
				out.accept(
						MoveStep.simple(x, y + 1, z, MoveStep.Kind.SWIM),
						PathCosts.SWIM * 0.90 + TerrainAnalyzer.hazardPenalty(terrain, x, y + 1, z));
			}
			// Only dive down in A* when the goal is actually below our current Y (avoids flooding deep ocean floors;
			// CompanionSwimController physically dives ~1 block below surfaceY during horizontal surface swims).
			if (ctx.goalY() < y && terrain.isLoaded(x, y - 1, z) && terrain.cellAt(x, y - 1, z) == CellType.WATER) {
				out.accept(
						MoveStep.simple(x, y - 1, z, MoveStep.Kind.SWIM),
						PathCosts.SWIM * 1.10 + TerrainAnalyzer.hazardPenalty(terrain, x, y - 1, z));
			}
		}

		// 3. Ladders / vines vertical CLIMB
		if (ctx.onClimbable() || terrain.cellAt(x, y + 1, z) == CellType.CLIMBABLE) {
			if (TerrainAnalyzer.isClearHeadroom(terrain, x, y + 1, z)) {
				out.accept(MoveStep.simple(x, y + 1, z, MoveStep.Kind.CLIMB), PathCosts.CLIMB);
			}
		}
		if (terrain.cellAt(x, y - 1, z) == CellType.CLIMBABLE
				&& TerrainAnalyzer.isClearHeadroom(terrain, x, y - 1, z)) {
			out.accept(MoveStep.simple(x, y - 1, z, MoveStep.Kind.CLIMB), PathCosts.CLIMB);
		}
	}

	private static boolean isWaterOrPassable(CellType cell) {
		return cell == CellType.WATER || cell.isFreelyPassable();
	}
}
