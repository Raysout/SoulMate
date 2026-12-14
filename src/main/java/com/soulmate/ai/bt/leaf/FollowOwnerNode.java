package com.soulmate.ai.bt.leaf;

import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.config.SoulMateConfig;

/**
 * Keeps the companion at a comfortable following distance from its owner without crowding them.
 * Throttles path recalculation to prevent navigation stuttering and handles airborne/unreachable owners smoothly.
 */
public final class FollowOwnerNode implements BtNode {
	private static final double START_FOLLOW_DIST_SQ = 4.6 * 4.6;
	private static final double START_FOLLOW_RUNNING_DIST_SQ = 3.5 * 3.5;
	private static final double STOP_FOLLOW_DIST_SQ = 2.8 * 2.8;
	private static final double SPRINT_FOLLOW_DIST_SQ = 12.5 * 12.5;
	private static final double STUCK_TELEPORT_DIST_SQ = 12.0 * 12.0;
	private static final double REPATH_MOVE_SQ = 1.4 * 1.4;
	private static final long REPATH_INTERVAL_TICKS = 6L;
	private static final long STUCK_RECOVERY_TICKS = 40L;
	private static final long START_REACTION_TICKS = 4L;
	// Smooth pace-matched speed curve (at MOVEMENT_SPEED=0.28 without vanilla sprint multiplier):
	// 0.90 = ~2.8 b/s calm walk; 1.16 = ~4.6 b/s jog; 1.29 = ~5.75 b/s smooth catch-up (matches player sprint 5.61 b/s).
	private static final double WALK_SPEED = 0.90;
	private static final double CALM_JOG_SPEED = 1.16;
	private static final double CATCHUP_SPEED = 1.29;
	private static final double SPEED_RAMP_MIN_DIST = 4.5;
	private static final double SPEED_RAMP_SPAN = 8.5;

	private boolean following = false;
	private long noticedFarGameTime = Long.MIN_VALUE;
	private long lastRepathGameTime = Long.MIN_VALUE;
	private long unreachableSinceGameTime = Long.MIN_VALUE;
	private double lastTargetX;
	private double lastTargetY;
	private double lastTargetZ;

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		long now = ctx.gameTime();

		var body = view.body();
		var motor = view.motor();
		var social = view.social();
		if (view.mind().stance() == CompanionStance.STAY) {
			if (following || noticedFarGameTime != Long.MIN_VALUE) {
				resetState();
				motor.stop();
			}
			return BtStatus.FAILURE;
		}

		boolean ownerPresent = ctx.blackboard()
				.get(CompanionMemoryKeys.OWNER_PRESENT, now)
				.orElse(social.isOwnerOnline() && social.isOwnerInSameDimension());
		if (!ownerPresent) {
			return BtStatus.FAILURE;
		}

		double distSq = ctx.blackboard()
				.get(CompanionMemoryKeys.OWNER_DISTANCE_SQ, now)
				.orElse(social.distanceToOwnerSq());

		double teleportDist = SoulMateConfig.current().teleportFallbackDistance();
		if (distSq > teleportDist * teleportDist) {
			resetState();
			motor.stop();
			// If owner is flying/over lava with no safe landing cell, wait calmly instead of teleporting into danger
			return motor.teleportNearOwner() ? BtStatus.SUCCESS : BtStatus.RUNNING;
		}

		// Never stop floating in water or stranded on own scaffold while owner is standing on dry land
		boolean shouldExitWaterOrScaffold = view.isStandingOnOwnScaffold()
				|| (body.isInWater() && !social.isOwnerInWater());
		boolean ownerRunning = view.isOwnerRunning();
		double startThresholdSq = ownerRunning ? START_FOLLOW_RUNNING_DIST_SQ : START_FOLLOW_DIST_SQ;
		double thresholdSq = shouldExitWaterOrScaffold
				? 1.5 * 1.5
				: (following ? STOP_FOLLOW_DIST_SQ : startThresholdSq);
		if (distSq > thresholdSq) {
			// Brief natural reaction pause (~0.2s) only when owner is calm & close; react immediately if owner is running away
			if (!following && !ownerRunning && !view.isStandingOnOwnScaffold() && distSq < SPRINT_FOLLOW_DIST_SQ) {
				if (noticedFarGameTime == Long.MIN_VALUE) {
					noticedFarGameTime = now;
					body.lookAt(social.ownerX(), social.ownerEyeY(), social.ownerZ());
					return BtStatus.RUNNING;
				}
				if (now - noticedFarGameTime < START_REACTION_TICKS) {
					body.lookAt(social.ownerX(), social.ownerEyeY(), social.ownerZ());
					return BtStatus.RUNNING;
				}
			}
			following = true;
			double ox = social.ownerX();
			double oy = social.ownerY();
			double oz = social.ownerZ();

			// Do NOT call body.lookAt() while actively navigating:
			// LookControl fights MoveControl's path direction (and expires between throttled BT ticks),
			// causing rapid left-right body oscillation while running.
			if (shouldRepath(view, ox, oy, oz, now)) {
				double speed = computePaceMatchedSpeed(Math.sqrt(distSq), ownerRunning);
				boolean accepted = motor.navigateToOwner(speed);
				lastRepathGameTime = now;
				lastTargetX = ox;
				lastTargetY = oy;
				lastTargetZ = oz;

				if (accepted) {
					unreachableSinceGameTime = Long.MIN_VALUE;
				} else {
					if (unreachableSinceGameTime == Long.MIN_VALUE) {
						unreachableSinceGameTime = now;
					} else if (distSq > STUCK_TELEPORT_DIST_SQ && now - unreachableSinceGameTime >= STUCK_RECOVERY_TICKS) {
						resetState();
						motor.stop();
						return motor.teleportNearOwner() ? BtStatus.SUCCESS : BtStatus.FAILURE;
					}
				}
			}
			return BtStatus.RUNNING;
		}

		if (following || noticedFarGameTime != Long.MIN_VALUE) {
			resetState();
			view.motor().stop();
			view.body().lookAt(view.social().ownerX(), view.social().ownerEyeY(), view.social().ownerZ());
		}
		return BtStatus.FAILURE;
	}

	/**
	 * Pure pace-matching helper: calm walk/jog near a strolling owner, smooth sprint catch-up when the owner
	 * is sprinting or pulling ahead (> 6 blocks), never exceeding natural player sprint pace.
	 */
	public static double computePaceMatchedSpeed(double dist, boolean ownerRunning) {
		double t = Math.max(0.0, Math.min(1.0, (dist - SPEED_RAMP_MIN_DIST) / SPEED_RAMP_SPAN));
		double topSpeed = (ownerRunning || dist >= 9.0) ? CATCHUP_SPEED : CALM_JOG_SPEED;
		if (ownerRunning && dist >= 5.5) {
			t = Math.max(t, 0.88);
		}
		return WALK_SPEED + (topSpeed - WALK_SPEED) * t;
	}

	private boolean shouldRepath(CompanionView view, double ox, double oy, double oz, long now) {
		if (!view.motor().isNavigating() || lastRepathGameTime == Long.MIN_VALUE) {
			return true;
		}
		if (now - lastRepathGameTime >= REPATH_INTERVAL_TICKS) {
			return true;
		}
		double dx = ox - lastTargetX;
		double dy = oy - lastTargetY;
		double dz = oz - lastTargetZ;
		return (dx * dx + dy * dy + dz * dz) >= REPATH_MOVE_SQ;
	}

	private void resetState() {
		following = false;
		noticedFarGameTime = Long.MIN_VALUE;
		lastRepathGameTime = Long.MIN_VALUE;
		unreachableSinceGameTime = Long.MIN_VALUE;
	}

	@Override
	public void onStop(BtContext ctx) {
		resetState();
		ctx.companion().motor().stop();
	}
}
