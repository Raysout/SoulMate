package com.soulmate.core.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Classifies whether a log block belongs to a natural tree rather than a player-built log cabin or pillar.
 * Requires: natural soil beneath the trunk root, absence of nearby building/interior blocks, and natural canopy leaves.
 */
public final class TreeStructureClassifier {
	private static final int MAX_TRUNK_SCAN = 16;
	private static final int MIN_NATURAL_LEAVES = 2;

	private TreeStructureClassifier() {
	}

	public static boolean isNaturalTreeLog(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(BlockTags.LOGS)) {
			return false;
		}
		// 1. Walk down to the lowest connected log of this trunk
		BlockPos.MutableBlockPos cursor = pos.mutable();
		int rootY = pos.getY();
		int minY = Math.max(level.getMinY() + 1, pos.getY() - MAX_TRUNK_SCAN);
		while (rootY > minY) {
			cursor.set(pos.getX(), rootY - 1, pos.getZ());
			if (!level.getBlockState(cursor).is(BlockTags.LOGS)) {
				break;
			}
			rootY--;
		}

		// 2. Verify natural soil beneath the trunk root (rejects log cabins on planks/stone/cobble floors)
		cursor.set(pos.getX(), rootY - 1, pos.getZ());
		if (!isNaturalTreeSoil(level.getBlockState(cursor))) {
			return false;
		}

		// 3. Scan upward along the trunk for natural leaves AND reject if building blocks are adjacent
		BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
		int naturalLeaves = 0;
		for (int up = 0; up <= MAX_TRUNK_SCAN; up++) {
			int ty = rootY + up;
			if (ty >= level.getMaxY()) {
				break;
			}
			cursor.set(pos.getX(), ty, pos.getZ());
			BlockState trunkState = level.getBlockState(cursor);
			if (up > 0 && !trunkState.is(BlockTags.LOGS)) {
				if (isNaturalLeaf(trunkState)) {
					naturalLeaves++;
					// Count surrounding canopy leaves on the cap layer above the top trunk log
					for (int dx = -2; dx <= 2; dx++) {
						for (int dz = -2; dz <= 2; dz++) {
							if (dx == 0 && dz == 0) {
								continue;
							}
							check.set(pos.getX() + dx, ty, pos.getZ() + dz);
							if (isNaturalLeaf(level.getBlockState(check))) {
								naturalLeaves++;
							}
						}
					}
				}
				break;
			}
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					if (dx == 0 && dz == 0) {
						continue;
					}
					check.set(pos.getX() + dx, ty, pos.getZ() + dz);
					BlockState neighbor = level.getBlockState(check);
					if (up <= 4 && isBuildingBlock(neighbor)) {
						return false;
					}
					if (isNaturalLeaf(neighbor)) {
						naturalLeaves++;
					}
				}
			}
		}
		return naturalLeaves >= MIN_NATURAL_LEAVES;
	}

	public static boolean isNaturalTreeSoil(BlockState state) {
		return state.is(BlockTags.DIRT)
				|| state.is(Blocks.GRASS_BLOCK)
				|| state.is(Blocks.PODZOL)
				|| state.is(Blocks.MYCELIUM)
				|| state.is(Blocks.MOSS_BLOCK)
				|| state.is(Blocks.MUD)
				|| state.is(Blocks.MUDDY_MANGROVE_ROOTS)
				|| state.is(BlockTags.SAND)
				|| state.is(Blocks.CLAY)
				|| state.is(Blocks.GRAVEL)
				|| state.is(Blocks.NETHERRACK)
				|| state.is(Blocks.CRIMSON_NYLIUM)
				|| state.is(Blocks.WARPED_NYLIUM)
				|| state.is(Blocks.SOUL_SOIL);
	}

	public static boolean isBuildingBlock(BlockState state) {
		if (state.isAir()) {
			return false;
		}
		return state.is(BlockTags.PLANKS)
				|| state.is(BlockTags.DOORS)
				|| state.is(BlockTags.TRAPDOORS)
				|| state.is(BlockTags.BEDS)
				|| state.is(BlockTags.WOODEN_SLABS)
				|| state.is(BlockTags.WOODEN_STAIRS)
				|| state.is(BlockTags.WOOL)
				|| state.is(Blocks.GLASS)
				|| state.is(Blocks.GLASS_PANE)
				|| state.is(Blocks.COBBLESTONE)
				|| state.is(Blocks.STONE_BRICKS)
				|| state.is(Blocks.CRAFTING_TABLE)
				|| state.is(Blocks.FURNACE)
				|| state.is(Blocks.CHEST)
				|| state.is(Blocks.BARREL)
				|| state.is(Blocks.TORCH)
				|| state.is(Blocks.WALL_TORCH)
				|| state.is(Blocks.LANTERN);
	}

	private static boolean isNaturalLeaf(BlockState state) {
		if (!state.is(BlockTags.LEAVES)) {
			return false;
		}
		return !state.hasProperty(LeavesBlock.PERSISTENT) || !state.getValue(LeavesBlock.PERSISTENT);
	}
}
