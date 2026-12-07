package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.Posture;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Cooperative night-time routine: when the owner sleeps in a bed, the companion searches for a nearby
 * unoccupied bed and sleeps alongside them — or keeps a polite crouch-guard beside the owner if no free bed exists.
 * Wakes immediately upon owner waking, danger, or an explicit order.
 */
public final class SleepNearbyImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("sleep_nearby");
	private static final int BED_SEARCH_RADIUS = 10;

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
		var body = ctx.companion().body();
		if (!situation.ownerPresent() || situation.hostileNearOwner()) {
			if (body.isSleeping()) {
				body.stopSleeping();
			}
			return ImpulseScore.NONE;
		}
		if (situation.ownerActivity() == OwnerActivity.SLEEPING) {
			return ImpulseScore.of(0.78, 20, 40, "owner_sleeping");
		}
		if (body.isSleeping()) {
			body.stopSleeping();
		}
		return ImpulseScore.NONE;
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new SleepOrGuardNode();
	}

	private static final class SleepOrGuardNode implements BtNode {
		private BlockPos3i targetBed;
		private boolean bedUnreachable = false;
		private boolean recordedSleep = false;

		@Override
		public BtStatus tick(BtContext ctx) {
			var view = ctx.companion();
			var body = view.body();
			var motor = view.motor();
			var situation = view.mind().situation();

			if (!situation.ownerPresent() || situation.hostileNearOwner()
					|| situation.ownerActivity() != OwnerActivity.SLEEPING) {
				if (body.isSleeping()) {
					body.stopSleeping();
				}
				body.setCrouching(false);
				body.setPosture(Posture.NEUTRAL);
				motor.stop();
				return BtStatus.SUCCESS;
			}

			if (body.isSleeping()) {
				body.setPosture(Posture.RELAXED_SIT);
				body.setExpressionMood(ExpressionMood.SLEEPY);
				return BtStatus.RUNNING;
			}

			if (!bedUnreachable && targetBed == null) {
				Optional<BlockPos3i> bedOpt = view.world().findNearestFreeBed(BED_SEARCH_RADIUS);
				if (bedOpt.isPresent()) {
					targetBed = bedOpt.get();
				} else {
					bedUnreachable = true;
				}
			}

			if (!bedUnreachable && targetBed != null) {
				double dx = (targetBed.x() + 0.5) - body.x();
				double dy = (targetBed.y() + 0.5) - body.y();
				double dz = (targetBed.z() + 0.5) - body.z();
				if (dx * dx + dy * dy + dz * dz > 2.8 * 2.8) {
					PathStepStatus step = motor.stepToBlock(
							targetBed.x(), targetBed.y(), targetBed.z(),
							2.5, 1.08, false, false, false);
					if (step == PathStepStatus.UNREACHABLE) {
						bedUnreachable = true;
						targetBed = null;
					} else if (step != PathStepStatus.ARRIVED) {
						return BtStatus.RUNNING;
					}
				}
				if (targetBed != null) {
					motor.stop();
					if (!body.focusWorldAction(targetBed.x() + 0.5, targetBed.y() + 0.5, targetBed.z() + 0.5)) {
						return BtStatus.RUNNING;
					}
					if (body.startSleepingAt(targetBed.x(), targetBed.y(), targetBed.z())) {
						if (!recordedSleep) {
							recordedSleep = true;
							view.mind().recordMemory(MemoryEvent.of(MemoryEventType.CUSTOM, "slept_in_bed", ctx.gameTime(), 4));
						}
						body.setPosture(Posture.RELAXED_SIT);
						body.setExpressionMood(ExpressionMood.SLEEPY);
						return BtStatus.RUNNING;
					}
					bedUnreachable = true;
					targetBed = null;
				}
			}

			// Fallback when no free bed is available: politely keep watch beside the sleeping owner
			if (situation.ownerDistanceSq() > 10.0) {
				motor.navigateToOwner(1.06);
			} else {
				motor.stop();
				body.setPosture(Posture.ALERT);
				body.setCrouching(true);
				body.lookAt(view.social().ownerX(), view.social().ownerEyeY(), view.social().ownerZ());
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			var body = ctx.companion().body();
			if (body.isSleeping()) {
				body.stopSleeping();
			}
			body.setCrouching(false);
			body.setPosture(Posture.NEUTRAL);
			ctx.companion().motor().stop();
			targetBed = null;
			bedUnreachable = false;
			recordedSleep = false;
		}
	}
}
