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
 * Generates cardinal level WALK and strict anti-corner-clipping DIAGONAL transitions.
 */
public final class WalkAndDiagonalRule implements MovementRule {
	public static final Identifier ID = SoulMateMod.id("move_walk_diagonal");
	private static final int[] DIAG_DX = {1, 1, -1, -1};
	private static final int[] DIAG_DZ = {1, -1, 1, -1};

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 10; }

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
			if (terrain.cellAt(nx, y, nz).isFreelyPassable()
					&& terrain.cellAt(nx, y + 1, nz).isFreelyPassable()
					&& terrain.cellAt(nx, y - 1, nz).isSolidFloor()) {
				out.accept(
						MoveStep.simple(nx, y, nz, MoveStep.Kind.WALK),
						PathCosts.WALK + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
			}
		}

		for (int i = 0; i < 4; i++) {
			int dx = DIAG_DX[i], dz = DIAG_DZ[i];
			int nx = x + dx, nz = z + dz;
			if (!terrain.isLoaded(nx, y, nz)) {
				continue;
			}
			if (!terrain.cellAt(nx, y - 1, nz).isSolidFloor()
					|| !TerrainAnalyzer.isClearHeadroom(terrain, nx, y, nz)
					|| !TerrainAnalyzer.isClearHeadroom(terrain, x + dx, y, z)
					|| !TerrainAnalyzer.isClearHeadroom(terrain, x, y, z + dz)) {
				continue;
			}
			if (terrain.cellAt(x + dx, y - 1, z) == CellType.FENCE
					|| terrain.cellAt(x, y - 1, z + dz) == CellType.FENCE) {
				continue;
			}
			out.accept(
					MoveStep.simple(nx, y, nz, MoveStep.Kind.DIAGONAL),
					PathCosts.DIAGONAL + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
		}
	}
}
