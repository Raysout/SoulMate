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

import java.util.Optional;

/**
 * Generates OPEN_DOOR, OPEN_GATE, and redstone ACTIVATE_DOOR transitions.
 */
public final class DoorAndGateRule implements MovementRule {
	public static final Identifier ID = SoulMateMod.id("move_door_gate");

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 40; }

	@Override
	public void generate(MovementContext ctx, NeighborConsumer out) {
		TerrainView terrain = ctx.terrain();
		PathCapabilities caps = ctx.caps();
		int x = ctx.x(), y = ctx.y(), z = ctx.z();

		for (int i = 0; i < 4; i++) {
			int nx = x + TerrainAnalyzer.CARDINAL_DX[i];
			int nz = z + TerrainAnalyzer.CARDINAL_DZ[i];
			if (!terrain.isLoaded(nx, y, nz) || !terrain.cellAt(nx, y - 1, nz).isSolidFloor()) {
				continue;
			}
			CellType targetFeet = terrain.cellAt(nx, y, nz);
			CellType targetHead = terrain.cellAt(nx, y + 1, nz);
			if (targetFeet == CellType.WOODEN_DOOR && caps.canOpenDoors()
					&& (targetHead == CellType.WOODEN_DOOR || targetHead.isFreelyPassable())) {
				out.accept(
						MoveStep.withInteract(nx, y, nz, MoveStep.Kind.OPEN_DOOR, new BlockPos3i(nx, y, nz)),
						PathCosts.OPEN_DOOR + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
			} else if (targetFeet == CellType.FENCE_GATE && caps.canOpenFenceGates() && targetHead.isFreelyPassable()) {
				out.accept(
						MoveStep.withInteract(nx, y, nz, MoveStep.Kind.OPEN_GATE, new BlockPos3i(nx, y, nz)),
						PathCosts.OPEN_GATE + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
			} else if (targetFeet == CellType.IRON_DOOR && caps.canUseRedstoneActivators()
					&& (targetHead == CellType.IRON_DOOR || targetHead.isFreelyPassable())) {
				Optional<BlockPos3i> activator = terrain.findDoorActivator(nx, y, nz);
				if (activator.isPresent()) {
					out.accept(
							MoveStep.withTwoTargets(
									nx, y, nz, MoveStep.Kind.ACTIVATE_DOOR, activator.get(), new BlockPos3i(nx, y, nz)),
							PathCosts.ACTIVATE_DOOR + TerrainAnalyzer.hazardPenalty(terrain, nx, y, nz));
				}
			}
		}
	}
}
