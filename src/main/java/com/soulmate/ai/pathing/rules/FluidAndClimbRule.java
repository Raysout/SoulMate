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
 * Generates SWIM (water traversal & shore exit) and CLIMB (ladders/vines up and down) transitions.
 */
public final class FluidAndClimbRule implements MovementRule {
	public static final Identifier ID = SoulMateMod.id("move_fluid_climb");

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 30; }

	@Override
	public void generate(MovementContext ctx, NeighborConsumer out) {
		TerrainView terrain = ctx.terrain();
		int x = ctx.x(), y = ctx.y(), z = ctx.z();

		for (int i = 0; i < 4; i++) {
			int nx = x + TerrainAnalyzer.CARDINAL_DX[i];
			int nz = z + TerrainAnalyzer.CARDINAL_DZ[i];
			if (!terrain.isLoaded(nx, y, nz)) {
				continue;
			}
			CellType targetFeet = terrain.cellAt(nx, y, nz);
			CellType targetHead = terrain.cellAt(nx, y + 1, nz);
			if (targetFeet == CellType.WATER && (targetHead.isFreelyPassable() || targetHead == CellType.WATER)) {
				out.accept(
						MoveStep.simple(nx, y, nz, MoveStep.Kind.SWIM),
						PathCosts.SWIM + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
			} else if (ctx.inWater() && targetFeet.isSolidFloor()
					&& TerrainAnalyzer.isClearHeadroom(terrain, nx, y + 1, nz)
					&& terrain.cellAt(x, y + 2, z).isFreelyPassable()) {
				out.accept(
						MoveStep.simple(nx, y + 1, nz, MoveStep.Kind.SWIM),
						PathCosts.SWIM + TerrainAnalyzer.hazardPenalty(terrain, nx, y + 1, nz));
			}
		}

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
}
