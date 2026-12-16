package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.ai.mind.progression.BranchProgressionMemory;
import com.soulmate.ai.mind.progression.OwnerEngagementTracker;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.api.mind.progression.ObservationEvent;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Brain v3 proactive cooperative impulse: when the owner is deeply focused on a branch activity
 * (chopping, mining, gardening, building, hunting) and the companion has unlocked that branch
 * (Lv >= 1) and is not emotionally refusing, the companion joins in nearby while strictly
 * excluding the exact block the owner is working on.
 */
public final class ProactiveCoopImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("proactive_coop");
	private static final float EMOTIONAL_REFUSAL_THRESHOLD = 0.65f;
	private static final long MAX_COOP_BURST_TICKS = 140L;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.SOCIAL;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		var cfg = SoulMateConfig.current().progressionAndCoop();
		if (!cfg.proactiveCoopEnabled()) {
			return ImpulseScore.NONE;
		}
		var view = ctx.companion();
		if (situation.hostileNearOwner() || !situation.ownerPresent() || situation.ownerDistanceSq() > 24.0 * 24.0) {
			return ImpulseScore.NONE;
		}
		CompanionStance stance = view.mind().stance();
		if (stance == CompanionStance.STAY) {
			return ImpulseScore.NONE;
		}
		if (stance == CompanionStance.FOLLOW && !cfg.proactiveCoopInFollowStance()) {
			return ImpulseScore.NONE;
		}

		// Respect Stage 12 emotional refusals (offended or burned out companions won't volunteer)
		var emoOpt = view.mind().memories().peek(EmotionPersonalityMemory.TYPE);
		if (emoOpt.isPresent()) {
			EmotionPersonalityMemory emo = emoOpt.get();
			if (emo.get(EmotionType.OFFENDED) >= EMOTIONAL_REFUSAL_THRESHOLD
					|| emo.get(EmotionType.DEPRESSION) >= EMOTIONAL_REFUSAL_THRESHOLD) {
				return ImpulseScore.NONE;
			}
		}

		var progOpt = view.mind().memories().peek(BranchProgressionMemory.TYPE);
		if (progOpt.isEmpty()) {
			return ImpulseScore.NONE;
		}
		BranchProgressionMemory prog = progOpt.get();
		Optional<OwnerEngagementTracker.EngagementSignal> signalOpt = prog.engagementTracker().activeEngagement(ctx.gameTime());
		if (signalOpt.isEmpty()) {
			return ImpulseScore.NONE;
		}
		OwnerEngagementTracker.EngagementSignal signal = signalOpt.get();
		if (!prog.isUnlocked(signal.branchId())) {
			return ImpulseScore.NONE;
		}
		if (!isSupportedCoopBranch(signal.branchId())) {
			return ImpulseScore.NONE;
		}

		double diligenceBonus = emoOpt.map(e -> e.axes().diligence() * 0.06).orElse(0.0);
		double score = Math.clamp(0.62 + diligenceBonus, 0.52, 0.72);
		return ImpulseScore.of(score, 40, 160, "proactive_coop:" + signal.branchId().getPath());
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new ProactiveCoopNode();
	}

	private static boolean isSupportedCoopBranch(Identifier branchId) {
		return LifeBranchDefinition.LUMBERJACK.equals(branchId)
				|| LifeBranchDefinition.MINER.equals(branchId)
				|| LifeBranchDefinition.GARDENER.equals(branchId)
				|| LifeBranchDefinition.BUILDER.equals(branchId);
	}

	private static final class ProactiveCoopNode implements BtNode {
		private Identifier branchId;
		private BlockPos3i excludedOwnerBlock;
		private BlockPos3i targetBlock;
		private long startedAt = Long.MIN_VALUE;
		private float breakProgress = 0.0f;

		@Override
		public BtStatus tick(BtContext ctx) {
			var view = ctx.companion();
			long now = ctx.gameTime();
			var prog = view.mind().memories().get(BranchProgressionMemory.TYPE);

			if (startedAt == Long.MIN_VALUE) {
				Optional<OwnerEngagementTracker.EngagementSignal> sigOpt = prog.engagementTracker().activeEngagement(now);
				if (sigOpt.isEmpty()) {
					return BtStatus.FAILURE;
				}
				OwnerEngagementTracker.EngagementSignal sig = sigOpt.get();
				this.branchId = sig.branchId();
				this.excludedOwnerBlock = sig.lastActionPos();
				this.startedAt = now;
				this.targetBlock = findSafeCoopTarget(ctx, branchId, excludedOwnerBlock);
				prog.markActiveProactiveBranch(branchId, now + MAX_COOP_BURST_TICKS);
				if (targetBlock == null) {
					return BtStatus.FAILURE;
				}
			}

			if (now - startedAt > MAX_COOP_BURST_TICKS || targetBlock == null) {
				view.motor().stop();
				return BtStatus.SUCCESS;
			}

			// Refresh excluded block so we never touch what the owner just broke
			prog.engagementTracker().activeEngagement(now).ifPresent(sig -> this.excludedOwnerBlock = sig.lastActionPos());
			if (targetBlock.equals(excludedOwnerBlock)) {
				targetBlock = findSafeCoopTarget(ctx, branchId, excludedOwnerBlock);
				breakProgress = 0.0f;
				if (targetBlock == null) {
					view.motor().stop();
					return BtStatus.SUCCESS;
				}
			}

			double dx = (targetBlock.x() + 0.5) - view.body().x();
			double dy = (targetBlock.y() + 0.5) - view.body().y();
			double dz = (targetBlock.z() + 0.5) - view.body().z();
			double distSq = dx * dx + dy * dy + dz * dz;

			if (distSq > 3.6 * 3.6) {
				PathStepStatus step = view.motor().stepToBlock(
						targetBlock.x(), targetBlock.y(), targetBlock.z(),
						2.8, 1.15, false, false, false);
				if (step == PathStepStatus.UNREACHABLE) {
					view.motor().stop();
					return BtStatus.FAILURE;
				}
				return BtStatus.RUNNING;
			}

			view.motor().stop();
			view.body().lookAt(targetBlock.x() + 0.5, targetBlock.y() + 0.5, targetBlock.z() + 0.5);

			if (LifeBranchDefinition.GARDENER.equals(branchId)) {
				boolean harvested = view.harvestRipeCropAndReplant(targetBlock.x(), targetBlock.y(), targetBlock.z());
				if (harvested) {
					prog.recordObservation(new ObservationEvent(branchId, "coop_harvest", 8.0f, targetBlock, now, true));
				}
				return BtStatus.SUCCESS;
			}

			if (LifeBranchDefinition.BUILDER.equals(branchId)) {
				// Builder co-op: stay nearby, watch and clear stray obstructions safely without breaking player blocks
				prog.recordObservation(new ObservationEvent(branchId, "coop_assist", 4.0f, targetBlock, now, true));
				return BtStatus.SUCCESS;
			}

			// Lumberjack / Miner co-op: break adjacent matching block safely
			if (view.isBlockAirOrReplaceable(targetBlock.x(), targetBlock.y(), targetBlock.z())) {
				return BtStatus.SUCCESS;
			}
			view.equipBestToolFor(targetBlock.x(), targetBlock.y(), targetBlock.z());
			if (!view.canHarvestBlock(targetBlock.x(), targetBlock.y(), targetBlock.z())) {
				return BtStatus.FAILURE;
			}
			float rate = Math.max(0.06f, view.destroyProgressPerTick(targetBlock.x(), targetBlock.y(), targetBlock.z()));
			breakProgress += rate;
			view.showBreakStage(targetBlock.x(), targetBlock.y(), targetBlock.z(), Math.min(9, (int) (breakProgress * 10.0f)));
			if (breakProgress >= 1.0f) {
				boolean broken = view.breakBlockWithDrops(targetBlock.x(), targetBlock.y(), targetBlock.z());
				view.showBreakStage(targetBlock.x(), targetBlock.y(), targetBlock.z(), -1);
				if (broken) {
					prog.recordObservation(new ObservationEvent(branchId, "coop_work", 8.0f, targetBlock, now, true));
				}
				return BtStatus.SUCCESS;
			}
			return BtStatus.RUNNING;
		}

		private static BlockPos3i findSafeCoopTarget(BtContext ctx, Identifier branchId, BlockPos3i anchor) {
			if (anchor == null) {
				return null;
			}
			var view = ctx.companion();
			Optional<BlockPos3i> found = Optional.empty();
			if (LifeBranchDefinition.LUMBERJACK.equals(branchId)) {
				found = view.findAdjacentNaturalLog(anchor);
			} else if (LifeBranchDefinition.MINER.equals(branchId)) {
				found = view.findAdjacentTargetBlock(anchor, "#c:ores")
						.or(() -> view.findAdjacentTargetBlock(anchor, "minecraft:coal_ore"))
						.or(() -> view.findAdjacentTargetBlock(anchor, "minecraft:iron_ore"));
			} else if (LifeBranchDefinition.GARDENER.equals(branchId)) {
				found = view.findAdjacentTargetBlock(anchor, "#minecraft:crops");
			} else if (LifeBranchDefinition.BUILDER.equals(branchId)) {
				// Stand 2 blocks aside from owner's build block
				return new BlockPos3i(anchor.x() + 2, anchor.y(), anchor.z());
			}
			if (found.isPresent() && !found.get().equals(anchor)) {
				return found.get();
			}
			return null;
		}
	}
}
