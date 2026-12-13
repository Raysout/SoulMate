package com.soulmate.core.util;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.core.world.WorldPerceptionService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Optional;
import java.util.function.BiPredicate;

/**
 * High-speed, time-bounded, zero-allocation-per-cell world block scanner.
 * Caches the current {@link LevelChunk} and {@link LevelChunkSection}, instantly skipping empty air sections
 * via {@link LevelChunkSection#hasOnlyAir()} so nearby trees and ores are found in 1 tick (&lt; 0.5 ms)
 * instead of stalling for seconds.
 */
public final class BudgetedBlockScanner {
	public static final int DEFAULT_BUDGET = 1024;
	private static final int MAX_RAW_CELLS_PER_CALL = 4096;
	private static final long MAX_SCAN_NANOS = 600_000L; // 0.6 ms hard ceiling per BT tick

	private BudgetedBlockScanner() {
	}

	public static Optional<BlockPos3i> stepScan(
			ServerLevel level,
			BudgetedScanCursor cursor,
			int budget,
			BiPredicate<ServerLevel, BlockPos> matcher) {
		int nonAirBudget = Math.max(64, Math.min(2048, budget));
		int minY = level.getMinY();
		int maxY = level.getMaxY();
		BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
		long deadline = System.nanoTime() + MAX_SCAN_NANOS;

		int lastChunkX = Integer.MIN_VALUE;
		int lastChunkZ = Integer.MIN_VALUE;
		LevelChunk lastChunk = null;
		int lastSectionIdx = Integer.MIN_VALUE;
		LevelChunkSection lastSection = null;

		int nonAirChecked = 0;
		for (int raw = 0; raw < MAX_RAW_CELLS_PER_CALL && nonAirChecked < nonAirBudget && !cursor.isCompleted(); raw++) {
			if ((raw & 63) == 63 && System.nanoTime() >= deadline) {
				break;
			}
			int x = cursor.currentX();
			int y = cursor.currentY();
			int z = cursor.currentZ();
			cursor.advance();

			if (y < minY || y >= maxY) {
				continue;
			}
			int cx = x >> 4;
			int cz = z >> 4;
			if (cx != lastChunkX || cz != lastChunkZ) {
				lastChunkX = cx;
				lastChunkZ = cz;
				lastChunk = level.getChunkSource().getChunkNow(cx, cz);
				lastSectionIdx = Integer.MIN_VALUE;
				lastSection = null;
			}
			if (lastChunk == null) {
				continue;
			}
			int sectionIdx = lastChunk.getSectionIndex(y);
			if (sectionIdx != lastSectionIdx) {
				lastSectionIdx = sectionIdx;
				LevelChunkSection[] sections = lastChunk.getSections();
				lastSection = (sectionIdx >= 0 && sectionIdx < sections.length) ? sections[sectionIdx] : null;
			}
			if (lastSection == null || lastSection.hasOnlyAir()) {
				continue;
			}
			BlockState state = lastSection.getBlockState(x & 15, y & 15, z & 15);
			if (state.isAir()) {
				continue;
			}
			nonAirChecked++;
			mutable.set(x, y, z);
			if (matcher.test(level, mutable)) {
				return Optional.of(new BlockPos3i(x, y, z));
			}
		}
		return Optional.empty();
	}

	/**
	 * Anti-griefing natural tree heuristic:
	 * Accepts a log block only if connected upward logs (or the log itself) are adjacent to natural
	 * (non-persistent) {@code #minecraft:leaves}, preventing the companion from dismantling wooden houses.
	 */
	public static boolean isNaturalTreeLog(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(BlockTags.LOGS)) {
			return false;
		}
		BlockPos.MutableBlockPos trunk = pos.mutable();
		BlockPos.MutableBlockPos leafCheck = new BlockPos.MutableBlockPos();

		for (int up = 0; up <= 16; up++) {
			int ty = pos.getY() + up;
			if (ty >= level.getMaxY()) {
				break;
			}
			trunk.set(pos.getX(), ty, pos.getZ());
			BlockState trunkState = level.getBlockState(trunk);
			if (up > 0 && !trunkState.is(BlockTags.LOGS)) {
				if (isNaturalLeaf(trunkState)) {
					return true;
				}
				break;
			}
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					if (dx == 0 && dz == 0) {
						continue;
					}
					leafCheck.set(pos.getX() + dx, ty, pos.getZ() + dz);
					if (isNaturalLeaf(level.getBlockState(leafCheck))) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean isNaturalLeaf(BlockState state) {
		if (!state.is(BlockTags.LEAVES)) {
			return false;
		}
		return !state.hasProperty(LeavesBlock.PERSISTENT) || !state.getValue(LeavesBlock.PERSISTENT);
	}

	/**
	 * Walks down a detected natural tree trunk so the companion always chops from the bottom exposed log upward,
	 * preventing mid-trunk cuts on slopes from severing the bottom stump from the upper leaves.
	 */
	public static BlockPos3i resolveLowestExposedTrunkLog(ServerLevel level, BlockPos3i foundLog) {
		BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos(foundLog.x(), foundLog.y(), foundLog.z());
		int lowestY = foundLog.y();
		for (int down = 1; down <= 6; down++) {
			int nextY = foundLog.y() - down;
			if (nextY < level.getMinY()) {
				break;
			}
			below.set(foundLog.x(), nextY, foundLog.z());
			if (!level.getBlockState(below).is(BlockTags.LOGS)) {
				break;
			}
			if (!WorldPerceptionService.isBlockExposed(level, below)) {
				break;
			}
			lowestY = nextY;
		}
		return lowestY == foundLog.y() ? foundLog : new BlockPos3i(foundLog.x(), lowestY, foundLog.z());
	}

	/**
	 * Matches a {@link BlockState} against either a block tag ({@code #minecraft:iron_ores})
	 * or a concrete block ID ({@code minecraft:stone} / {@code stone}).
	 */
	public static boolean matchesBlockOrTag(BlockState state, String spec) {
		if (state.isAir() || spec == null || spec.isBlank() || state.is(SoulMateTags.MINE_DENYLIST)) {
			return false;
		}
		String trimmed = spec.trim();
		if (trimmed.startsWith("#")) {
			Identifier tagId = parseId(trimmed.substring(1));
			if (tagId == null) {
				return false;
			}
			TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, tagId);
			return state.is(tagKey);
		}
		Identifier blockId = parseId(trimmed);
		if (blockId == null) {
			return false;
		}
		Block target = BuiltInRegistries.BLOCK.getValue(blockId);
		return target != null && state.is(target);
	}

	private static Identifier parseId(String raw) {
		if (raw.indexOf(':') < 0) {
			return Identifier.tryBuild("minecraft", raw);
		}
		return Identifier.tryParse(raw);
	}
}
