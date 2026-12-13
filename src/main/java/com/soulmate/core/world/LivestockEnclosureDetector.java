package com.soulmate.core.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Bounded BFS enclosure detector to distinguish penned player livestock from wild animals,
 * regardless of pen size (> 9x9) or wall material.
 */
public final class LivestockEnclosureDetector {
	public static final int DEFAULT_ESCAPE_RADIUS = 12;
	public static final int DEFAULT_MAX_VISITED = 160;

	@FunctionalInterface
	public interface StandableGrid {
		boolean canStandAt(int x, int y, int z);
	}

	private LivestockEnclosureDetector() {
	}

	public static boolean isEnclosed(ServerLevel level, BlockPos start) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		StandableGrid grid = (x, y, z) -> isStandableCell(level, cursor, x, y, z);
		return isEnclosed(grid, start.getX(), start.getY(), start.getZ(), DEFAULT_ESCAPE_RADIUS, DEFAULT_MAX_VISITED);
	}

	/**
	 * Pure-Java bounded BFS: returns {@code true} if no walkable path reaches {@code escapeRadius}
	 * within {@code maxVisited} expanded cells (meaning the animal is enclosed in a pen/room).
	 */
	public static boolean isEnclosed(
			StandableGrid grid, int startX, int startY, int startZ, int escapeRadius, int maxVisited) {
		ArrayDeque<long[]> queue = new ArrayDeque<>();
		Set<Long> visited = new HashSet<>();
		queue.add(new long[] {startX, startY, startZ});
		visited.add(packXZ(startX, startZ));

		int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		int expanded = 0;
		while (!queue.isEmpty() && expanded < maxVisited) {
			long[] cur = queue.poll();
			int cx = (int) cur[0], cy = (int) cur[1], cz = (int) cur[2];
			expanded++;
			if (Math.max(Math.abs(cx - startX), Math.abs(cz - startZ)) >= escapeRadius) {
				return false;
			}
			for (int[] d : dirs) {
				int nx = cx + d[0];
				int nz = cz + d[1];
				long xzKey = packXZ(nx, nz);
				if (visited.contains(xzKey)) {
					continue;
				}
				int resolvedY = Integer.MIN_VALUE;
				if (grid.canStandAt(nx, cy, nz)) {
					resolvedY = cy;
				} else if (grid.canStandAt(nx, cy + 1, nz)) {
					resolvedY = cy + 1;
				} else if (grid.canStandAt(nx, cy - 1, nz)) {
					resolvedY = cy - 1;
				}
				if (resolvedY != Integer.MIN_VALUE) {
					visited.add(xzKey);
					queue.add(new long[] {nx, resolvedY, nz});
				}
			}
		}
		// If we hit maxVisited without being boxed in, treat as open terrain (not enclosed)
		return expanded < maxVisited;
	}

	private static boolean isStandableCell(ServerLevel level, BlockPos.MutableBlockPos cursor, int x, int y, int z) {
		if (y <= level.getMinY() + 1 || y >= level.getMaxY() - 2) {
			return false;
		}
		cursor.set(x, y, z);
		if (!level.isLoaded(cursor)) {
			return false;
		}
		BlockState feet = level.getBlockState(cursor);
		if (!feet.getCollisionShape(level, cursor).isEmpty() || !feet.getFluidState().isEmpty()
				|| feet.is(BlockTags.FENCES) || feet.is(BlockTags.FENCE_GATES) || feet.is(BlockTags.WALLS)) {
			return false;
		}
		cursor.set(x, y + 1, z);
		if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
			return false;
		}
		cursor.set(x, y - 1, z);
		BlockState floor = level.getBlockState(cursor);
		if (floor.is(BlockTags.FENCES) || floor.is(BlockTags.FENCE_GATES) || floor.is(BlockTags.WALLS)) {
			return false;
		}
		return !floor.getCollisionShape(level, cursor).isEmpty();
	}

	private static long packXZ(int x, int z) {
		return (((long) x) << 32) ^ (z & 0xFFFFFFFFL);
	}
}
