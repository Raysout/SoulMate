package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.ChestCategory;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Autonomous base-routine impulse: when the companion's 26-slot backpack is >= 80% full (>= 21 occupied slots)
 * and a remembered base chest is within 24 blocks, physically walks to the chest via 3D A*, faces it,
 * and deposits surplus loot while preserving all gear and self-care food/scaffold reserves.
 */
public final class DepositToBaseChestImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("deposit_base_chest");
	public static final int FULL_SLOT_THRESHOLD = 21; // >= 80% of 26 backpack slots
	private static final double MAX_CHEST_DIST_SQ = 24.0 * 24.0;
	private static final long WALK_TIMEOUT_TICKS = 180L;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.COMFORT;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		var view = ctx.companion();
		if (situation.hostileNearOwner() || view.mind().stance() == CompanionStance.STAY) {
			return ImpulseScore.NONE;
		}
		if (view.bag().occupiedSlotCount() < FULL_SLOT_THRESHOLD) {
			return ImpulseScore.NONE;
		}
		BlockPos3i origin = new BlockPos3i(view.body().blockX(), view.body().blockY(), view.body().blockZ());
		ChestCategory preferred = view.bag().dominantSurplusCategory();
		Optional<BlockPos3i> chestOpt = view.mind().spatialMemory()
				.findBestChestForCategory(preferred, origin, 24.0, ctx.gameTime());
		if (chestOpt.isEmpty()) {
			return ImpulseScore.NONE;
		}
		BlockPos3i chest = chestOpt.get();
		if (view.mind().spatialMemory().isBlacklisted(chest, ctx.gameTime())) {
			return ImpulseScore.NONE;
		}
		double dx = (chest.x() + 0.5) - view.body().x();
		double dy = (chest.y() + 0.5) - view.body().y();
		double dz = (chest.z() + 0.5) - view.body().z();
		if (dx * dx + dy * dy + dz * dz > MAX_CHEST_DIST_SQ) {
			return ImpulseScore.NONE;
		}
		return ImpulseScore.of(0.58, 30, 200, "backpack_full_deposit");
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new DepositToChestNode();
	}

	private static final class DepositToChestNode implements BtNode {
		private BlockPos3i targetChest;
		private long startedAt = Long.MIN_VALUE;

		@Override
		public BtStatus tick(BtContext ctx) {
			var view = ctx.companion();
			var body = view.body();
			var motor = view.motor();
			long now = ctx.gameTime();

			if (targetChest == null) {
				BlockPos3i origin = new BlockPos3i(body.blockX(), body.blockY(), body.blockZ());
				ChestCategory preferred = view.bag().dominantSurplusCategory();
				targetChest = view.mind().spatialMemory()
						.findBestChestForCategory(preferred, origin, 24.0, now)
						.orElse(null);
				startedAt = now;
				if (targetChest == null) {
					return BtStatus.FAILURE;
				}
			}
			if (now - startedAt > WALK_TIMEOUT_TICKS) {
				motor.stop();
				return BtStatus.FAILURE;
			}

			double dx = (targetChest.x() + 0.5) - body.x();
			double dy = (targetChest.y() + 0.5) - body.y();
			double dz = (targetChest.z() + 0.5) - body.z();
			if (dx * dx + dy * dy + dz * dz > 3.2 * 3.2) {
				PathStepStatus step = motor.stepToBlock(
						targetChest.x(), targetChest.y(), targetChest.z(),
						2.8, 1.12, false, false, false);
				if (step == PathStepStatus.UNREACHABLE) {
					view.mind().spatialMemory().blacklistPos(targetChest, 200L, now);
					motor.stop();
					return BtStatus.FAILURE;
				}
				if (step != PathStepStatus.ARRIVED) {
					return BtStatus.RUNNING;
				}
			}

			motor.stop();
			if (!body.focusWorldAction(targetChest.x() + 0.5, targetChest.y() + 0.5, targetChest.z() + 0.5)) {
				return BtStatus.RUNNING;
			}
			body.swingHand();
			int moved = view.bag().depositSurplusToChest(targetChest.x(), targetChest.y(), targetChest.z());
			if (moved > 0) {
				view.mind().recordMemory(MemoryEvent.of(MemoryEventType.CUSTOM, "deposited_to_chest", now, 4));
				return BtStatus.SUCCESS;
			}
			// Chest full or nothing movable: pause before retrying
			view.mind().spatialMemory().blacklistPos(targetChest, 200L, now);
			return BtStatus.FAILURE;
		}

		@Override
		public void onStop(BtContext ctx) {
			targetChest = null;
			startedAt = Long.MIN_VALUE;
			ctx.companion().motor().stop();
		}
	}
}
