package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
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
import com.soulmate.api.pathing.PathStepStatus;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Anchor-holding impulse active exclusively in {@link CompanionStance#STAY}:
 * keeps the companion calmly within an 8-block radius of its stay anchor without following or teleporting to the owner.
 */
public final class StayNearAnchorImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("stay_near_anchor");
	private static final double MAX_DRIFT_DIST_SQ = 8.0 * 8.0;
	private static final double RETURN_STOP_DIST_SQ = 2.5 * 2.5;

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
		var mindCtrl = ctx.companion().mind();
		if (mindCtrl.stance() != CompanionStance.STAY) {
			return ImpulseScore.NONE;
		}
		Optional<BlockPos3i> anchorOpt = mindCtrl.stayAnchor();
		if (anchorOpt.isEmpty()) {
			return ImpulseScore.NONE;
		}
		BlockPos3i anchor = anchorOpt.get();
		var body = ctx.companion().body();
		double dx = (anchor.x() + 0.5) - body.x();
		double dz = (anchor.z() + 0.5) - body.z();
		if (dx * dx + dz * dz > MAX_DRIFT_DIST_SQ) {
			return ImpulseScore.of(0.78, 16, 20, "return_to_stay_anchor");
		}
		return ImpulseScore.NONE;
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		BlockPos3i anchor = ctx.companion().mind().stayAnchor().orElse(null);
		return new ReturnToAnchorNode(anchor);
	}

	private static final class ReturnToAnchorNode implements BtNode {
		private static final long TIMEOUT_TICKS = 120L;
		private final BlockPos3i anchor;
		private long startedAt = Long.MIN_VALUE;

		ReturnToAnchorNode(BlockPos3i anchor) {
			this.anchor = anchor;
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			if (anchor == null || ctx.companion().mind().stance() != CompanionStance.STAY) {
				ctx.companion().motor().stop();
				return BtStatus.FAILURE;
			}
			var body = ctx.companion().body();
			var motor = ctx.companion().motor();
			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			} else if (now - startedAt >= TIMEOUT_TICKS) {
				motor.stop();
				return BtStatus.FAILURE;
			}

			double dx = (anchor.x() + 0.5) - body.x();
			double dz = (anchor.z() + 0.5) - body.z();
			if (dx * dx + dz * dz <= RETURN_STOP_DIST_SQ) {
				motor.stop();
				return BtStatus.SUCCESS;
			}
			PathStepStatus status = motor.stepToBlock(
					anchor.x(), anchor.y() + 1, anchor.z(), 2.2, 1.05, false, true, false);
			if (status == PathStepStatus.UNREACHABLE) {
				motor.stop();
				return BtStatus.FAILURE;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			startedAt = Long.MIN_VALUE;
			ctx.companion().motor().stop();
		}
	}
}
