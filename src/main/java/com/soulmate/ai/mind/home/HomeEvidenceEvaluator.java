package com.soulmate.ai.mind.home;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.home.HomeEvidence;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Clean-room evidence scorer for Home Attachment v2 (0..100):
 * evaluates roof/walls (+20), bed &amp; nights stayed (+25 + 8/night), chests (+4 each),
 * workstations (+4 each), and cozy blocks (+2 each).
 */
public final class HomeEvidenceEvaluator {
	public static final int CONFIRM_SCORE_THRESHOLD = 35;

	private HomeEvidenceEvaluator() {
	}

	/**
	 * Pure-Java deterministic scoring formula for unit tests and server scans.
	 */
	public static HomeEvidence scoreCounts(
			BlockPos3i center,
			boolean hasRoof,
			int wallSamples,
			boolean hasBed,
			int nightsStayed,
			int chestCount,
			int workstationCount,
			int cozyCount) {
		int roofWallScore = (hasRoof ? 12 : 0) + Math.min(8, Math.max(0, wallSamples) * 2);
		int bedScore = hasBed ? (25 + Math.min(24, Math.max(0, nightsStayed) * 8)) : 0;
		int chestScore = Math.min(16, Math.max(0, chestCount) * 4);
		int workstationScore = Math.min(12, Math.max(0, workstationCount) * 4);
		int cozyScore = Math.min(10, Math.max(0, cozyCount) * 2);
		int total = Math.clamp(roofWallScore + bedScore + chestScore + workstationScore + cozyScore, 0, 100);
		return new HomeEvidence(center, roofWallScore, bedScore, Math.max(0, nightsStayed),
				chestScore, workstationScore, cozyScore, total);
	}

	/**
	 * Scans a compact 11x7x11 volume around {@code center} on the server thread (budget-safe, 200-tick cadence).
	 */
	public static HomeEvidence scanAround(ServerLevel level, BlockPos center, int nightsStayed) {
		if (level == null || center == null) {
			return HomeEvidence.EMPTY;
		}
		boolean hasRoof = !level.canSeeSky(center.above());
		int wallSamples = 0;
		BlockPos[] cardinals = {
				center.north(2), center.south(2), center.east(2), center.west(2)
		};
		for (BlockPos p : cardinals) {
			if (level.getBlockState(p.above()).isSolid() || level.getBlockState(p.above(2)).isSolid()) {
				wallSamples++;
			}
		}

		boolean hasBed = false;
		int chests = 0;
		int workstations = 0;
		int cozy = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -5; dx <= 5; dx++) {
			for (int dy = -2; dy <= 4; dy++) {
				for (int dz = -5; dz <= 5; dz++) {
					cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
					BlockState state = level.getBlockState(cursor);
					if (state.isAir()) {
						continue;
					}
					if (!hasBed && state.is(BlockTags.BEDS)) {
						hasBed = true;
					} else if (state.getBlock() instanceof ChestBlock || state.getBlock() instanceof BarrelBlock) {
						chests++;
					} else if (state.getBlock() instanceof CraftingTableBlock
							|| state.getBlock() instanceof AbstractFurnaceBlock
							|| state.is(Blocks.ANVIL)
							|| state.is(Blocks.SMITHING_TABLE)
							|| state.is(Blocks.ENCHANTING_TABLE)) {
						workstations++;
					} else if (state.getBlock() instanceof CampfireBlock
							|| state.getBlock() instanceof LanternBlock
							|| state.getBlock() instanceof FlowerPotBlock
							|| state.is(Blocks.BOOKSHELF)
							|| state.is(BlockTags.WOOL_CARPETS)) {
						cozy++;
					}
				}
			}
		}
		return scoreCounts(
				new BlockPos3i(center.getX(), center.getY(), center.getZ()),
				hasRoof, wallSamples, hasBed, nightsStayed, chests, workstations, cozy);
	}
}
