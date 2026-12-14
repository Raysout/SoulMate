package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.MemoryKey;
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
 * Anchor-holding and explicit waypoint-travel impulse active in {@link CompanionStance#STAY}:
 * - In passive hold mode: gently returns to the stay anchor if drifted beyond 8 blocks.
 * - In explicit {@code gotoWaypoint} mode ({@link #KEY_PENDING_ANCHOR_ARRIVAL}): walks all the way to {@code <= 2.5} blocks
 *   using progress-based stall detection instead of a flat 120-tick timeout so long multi-hop routes succeed reliably.
 */
public final class StayNearAnchorImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("stay_near_anchor");
	public static final MemoryKey<Boolean> KEY_PENDING_ANCHOR_ARRIVAL = MemoryKey.of(
			SoulMateMod.id("pending_anchor_arrival"), Boolean.class);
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
		double distSq = dx * dx + dz * dz;

		boolean pendingArrival = ctx.blackboard().get(KEY_PENDING_ANCHOR_ARRIVAL, ctx.gameTime())
				.orElse(false);
		if (pendingArrival) {
			if (distSq <= RETURN_STOP_DIST_SQ) {
				ctx.blackboard().remove(KEY_PENDING_ANCHOR_ARRIVAL);
				return ImpulseScore.NONE;
			}
			return ImpulseScore.of(0.92, 10, 10, "goto_stay_anchor");
		}
		if (distSq > MAX_DRIFT_DIST_SQ) {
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
		private static final long STALL_TIMEOUT_TICKS = 45L;
		private static final long MAX_TRAVEL_TICKS = 1200L;
		private static final double PROGRESS_EPSILON = 0.45;
		private final BlockPos3i anchor;
		private long startedAt = Long.MIN_VALUE;
		private long lastProgressAt = Long.MIN_VALUE;
		private double bestDistSq = Double.POSITIVE_INFINITY;

		ReturnToAnchorNode(BlockPos3i anchor) {
			this.anchor = anchor;
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			if (anchor == null || ctx.companion().mind().stance() != CompanionStance.STAY) {
				ctx.companion().motor().stop();
				ctx.blackboard().remove(KEY_PENDING_ANCHOR_ARRIVAL);
				return BtStatus.FAILURE;
			}
			var body = ctx.companion().body();
			var motor = ctx.companion().motor();
			long now = ctx.gameTime();

			double dx = (anchor.x() + 0.5) - body.x();
			double dz = (anchor.z() + 0.5) - body.z();
			double distSq = dx * dx + dz * dz;

			if (distSq <= RETURN_STOP_DIST_SQ) {
				motor.stop();
				ctx.blackboard().remove(KEY_PENDING_ANCHOR_ARRIVAL);
				return BtStatus.SUCCESS;
			}

			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
				lastProgressAt = now;
				bestDistSq = distSq;
			} else {
				double bestDist = Math.sqrt(bestDistSq);
				double curDist = Math.sqrt(distSq);
				if (curDist <= bestDist - PROGRESS_EPSILON) {
					bestDistSq = distSq;
					lastProgressAt = now;
				}
				if (now - lastProgressAt >= STALL_TIMEOUT_TICKS || now - startedAt >= MAX_TRAVEL_TICKS) {
					motor.stop();
					ctx.blackboard().remove(KEY_PENDING_ANCHOR_ARRIVAL);
					return BtStatus.FAILURE;
				}
			}

			PathStepStatus status = motor.stepToBlock(
					anchor.x(), anchor.y(), anchor.z(), 2.0, 1.10, false, true, false);
			if (status == PathStepStatus.UNREACHABLE) {
				motor.stop();
				ctx.blackboard().remove(KEY_PENDING_ANCHOR_ARRIVAL);
				return BtStatus.FAILURE;
			}
			if (status == PathStepStatus.ARRIVED) {
				motor.stop();
				ctx.blackboard().remove(KEY_PENDING_ANCHOR_ARRIVAL);
				return BtStatus.SUCCESS;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			startedAt = Long.MIN_VALUE;
			lastProgressAt = Long.MIN_VALUE;
			bestDistSq = Double.POSITIVE_INFINITY;
			ctx.companion().motor().stop();
		}
	}
}
