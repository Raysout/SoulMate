package com.soulmate.core.world;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Single source of truth for hazardous blocks and safe standing-cell checks across spawning,
 * teleportation, danger retreat, perception, and 3D A* pathing.
 */
public final class TerrainSafetyHelper {
	private TerrainSafetyHelper() {
	}

	public static boolean isHazardBlock(BlockState state) {
		if (state == null || state.isAir()) {
			return false;
		}
		if (state.getFluidState().is(FluidTags.LAVA)) {
			return true;
		}
		Block block = state.getBlock();
		return block instanceof FireBlock
				|| block instanceof CampfireBlock
				|| block instanceof MagmaBlock
				|| block instanceof CactusBlock
				|| block instanceof SweetBerryBushBlock
				|| block instanceof PowderSnowBlock
				|| state.is(Blocks.WITHER_ROSE);
	}

	/**
	 * Returns {@code true} when {@code feet} is a loaded, dry, collision-free 2-block column
	 * standing on a solid, non-hazardous floor block.
	 */
	public static boolean isSafeStandingCell(Level level, BlockPos feet) {
		if (level == null || feet == null
				|| feet.getY() <= level.getMinY() + 1
				|| feet.getY() >= level.getMaxY() - 2
				|| !level.isLoaded(feet)) {
			return false;
		}
		BlockPos head = feet.above();
		BlockPos floor = feet.below();
		BlockState feetState = level.getBlockState(feet);
		BlockState headState = level.getBlockState(head);
		BlockState floorState = level.getBlockState(floor);
		if (!feetState.getFluidState().isEmpty()
				|| !headState.getFluidState().isEmpty()
				|| !floorState.getFluidState().isEmpty()) {
			return false;
		}
		if (!feetState.getCollisionShape(level, feet).isEmpty()
				|| !headState.getCollisionShape(level, head).isEmpty()
				|| floorState.getCollisionShape(level, floor).isEmpty()) {
			return false;
		}
		return !isHazardBlock(feetState) && !isHazardBlock(headState) && !isHazardBlock(floorState);
	}
}
