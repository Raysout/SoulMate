package com.soulmate.core.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Protects player-built structures during {@code mine_blocks} by refusing to mine crafted building
 * materials (planks, bricks, glass, stairs, slabs, walls, wool, terracotta) that sit within 2 blocks
 * of living-space markers (containers/BlockEntities, beds, doors, crafting tables, torches, lanterns).
 * Never blocks natural stone, deepslate, ores, dirt, sand, or gravel.
 */
public final class BuildingStructureGuard {
	private static final int CHECK_RADIUS = 2;

	private BuildingStructureGuard() {
	}

	public static boolean isProtectedBuildingBlock(ServerLevel level, BlockPos pos, BlockState state) {
		if (level == null || pos == null || state == null || !isCraftedBuildingMaterial(state)) {
			return false;
		}
		int livingMarkers = countNearbyLivingMarkers(level, pos);
		return isProtectedByLivingMarkers(true, livingMarkers);
	}

	/**
	 * Pure policy helper for unit testing.
	 */
	public static boolean isProtectedByLivingMarkers(boolean craftedMaterial, int nearbyLivingMarkers) {
		return craftedMaterial && nearbyLivingMarkers > 0;
	}

	public static boolean isCraftedBuildingMaterial(BlockState state) {
		if (state == null || state.isAir()) {
			return false;
		}
		if (state.is(BlockTags.PLANKS)
				|| state.is(BlockTags.STAIRS)
				|| state.is(BlockTags.SLABS)
				|| state.is(BlockTags.WALLS)
				|| state.is(BlockTags.WOOL)
				|| state.is(BlockTags.TERRACOTTA)) {
			return true;
		}
		Block b = state.getBlock();
		return b == Blocks.BRICKS
				|| b == Blocks.STONE_BRICKS
				|| b == Blocks.MOSSY_STONE_BRICKS
				|| b == Blocks.CRACKED_STONE_BRICKS
				|| b == Blocks.CHISELED_STONE_BRICKS
				|| b == Blocks.DEEPSLATE_BRICKS
				|| b == Blocks.DEEPSLATE_TILES
				|| b == Blocks.NETHER_BRICKS
				|| b == Blocks.QUARTZ_BLOCK
				|| b == Blocks.GLASS
				|| b == Blocks.TINTED_GLASS
				|| b instanceof StainedGlassBlock
				|| b instanceof IronBarsBlock;
	}

	private static int countNearbyLivingMarkers(ServerLevel level, BlockPos center) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int markers = 0;
		for (int dy = -CHECK_RADIUS; dy <= CHECK_RADIUS; dy++) {
			for (int dx = -CHECK_RADIUS; dx <= CHECK_RADIUS; dx++) {
				for (int dz = -CHECK_RADIUS; dz <= CHECK_RADIUS; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) {
						continue;
					}
					cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
					if (!level.isLoaded(cursor)) {
						continue;
					}
					BlockState neighbor = level.getBlockState(cursor);
					if (isLivingSpaceMarker(neighbor)) {
						markers++;
						return markers; // 1 marker is already sufficient to protect the wall/window
					}
				}
			}
		}
		return 0;
	}

	private static boolean isLivingSpaceMarker(BlockState state) {
		if (state.isAir()) {
			return false;
		}
		if (state.hasBlockEntity() || state.is(BlockTags.BEDS) || state.is(BlockTags.DOORS)) {
			return true;
		}
		Block b = state.getBlock();
		return b == Blocks.CRAFTING_TABLE
				|| b == Blocks.TORCH
				|| b == Blocks.WALL_TORCH
				|| b == Blocks.SOUL_TORCH
				|| b == Blocks.SOUL_WALL_TORCH
				|| b == Blocks.LANTERN
				|| b == Blocks.SOUL_LANTERN
				|| b == Blocks.GLASS_PANE;
	}
}
