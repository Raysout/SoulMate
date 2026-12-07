package com.soulmate.ai.bt.leaf;

import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Keeps the companion at a comfortable following distance from its owner without crowding them.
 * Throttles path recalculation to prevent navigation stuttering and handles airborne/unreachable owners smoothly.
 */
public final class FollowOwnerNode implements BtNode {
	private static final double START_FOLLOW_DIST_SQ = 4.6 * 4.6;
	private static final double STOP_FOLLOW_DIST_SQ = 2.8 * 2.8;
	private static final double SPRINT_FOLLOW_DIST_SQ = 12.5 * 12.5;
	private static final double TELEPORT_DIST_SQ = 28.0 * 28.0;
	private static final double STUCK_TELEPORT_DIST_SQ = 12.0 * 12.0;
	private static final double REPATH_MOVE_SQ = 1.6 * 1.6;
	private static final long REPATH_INTERVAL_TICKS = 10L;
	private static final long STUCK_RECOVERY_TICKS = 40L;
	private static final long START_REACTION_TICKS = 5L;
	// Smooth continuous distance curve (at MOVEMENT_SPEED=0.28 without vanilla sprint multiplier):
	// 0.90 = ~2.8 b/s calm walk; 1.20 = ~5.0 b/s natural run (below player sprint 5.61 b/s).
	private static final double WALK_SPEED = 0.90;
	private static final double CATCHUP_SPEED = 1.20;
	private static final double SPEED_RAMP_MIN_DIST = 5.0;
	private static final double SPEED_RAMP_SPAN = 10.0;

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

		boolean ownerPresent = ctx.blackboard()
				.get(CompanionMemoryKeys.OWNER_PRESENT, now)
				.orElse(view.isOwnerOnline() && view.isOwnerInSameDimension());
		if (!ownerPresent) {
			return BtStatus.FAILURE;
		}

		double distSq = ctx.blackboard()
				.get(CompanionMemoryKeys.OWNER_DISTANCE_SQ, now)
				.orElse(view.distanceToOwnerSq());

		if (distSq > TELEPORT_DIST_SQ) {
			resetState();
			view.stopNavigation();
			return view.teleportNearOwner() ? BtStatus.SUCCESS : BtStatus.FAILURE;
		}

		// Never stop floating in water or stranded on own scaffold while owner is standing on dry land
		boolean shouldExitWaterOrScaffold = view.isStandingOnOwnScaffold()
				|| (view.isInWater() && !view.isOwnerInWater());
		double thresholdSq = shouldExitWaterOrScaffold
				? 1.5 * 1.5
				: (following ? STOP_FOLLOW_DIST_SQ : START_FOLLOW_DIST_SQ);
		if (distSq > thresholdSq) {
			// Brief natural reaction pause (~0.25s) before starting to follow from standstill (skipped on own scaffold or far away)
			if (!following && !view.isStandingOnOwnScaffold() && distSq < SPRINT_FOLLOW_DIST_SQ) {
				if (noticedFarGameTime == Long.MIN_VALUE) {
					noticedFarGameTime = now;
					view.lookAt(view.ownerX(), view.ownerEyeY(), view.ownerZ());
					return BtStatus.RUNNING;
				}
				if (now - noticedFarGameTime < START_REACTION_TICKS) {
					view.lookAt(view.ownerX(), view.ownerEyeY(), view.ownerZ());
					return BtStatus.RUNNING;
				}
			}
			following = true;
			double ox = view.ownerX();
			double oy = view.ownerY();
			double oz = view.ownerZ();

			// Do NOT call view.lookAt() while actively navigating:
			// LookControl fights MoveControl's path direction (and expires between throttled BT ticks),
			// causing rapid left-right body oscillation while running.
			if (shouldRepath(view, ox, oy, oz, now)) {
				double dist = Math.sqrt(distSq);
				double t = Math.max(0.0, Math.min(1.0, (dist - SPEED_RAMP_MIN_DIST) / SPEED_RAMP_SPAN));
				double speed = WALK_SPEED + (CATCHUP_SPEED - WALK_SPEED) * t;
				boolean accepted = view.navigateToOwner(speed);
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
						view.stopNavigation();
						return view.teleportNearOwner() ? BtStatus.SUCCESS : BtStatus.FAILURE;
					}
				}
			}
			return BtStatus.RUNNING;
		}

		if (following || noticedFarGameTime != Long.MIN_VALUE) {
			resetState();
			view.stopNavigation();
			view.lookAt(view.ownerX(), view.ownerEyeY(), view.ownerZ());
		}
		return BtStatus.FAILURE;
	}

	private boolean shouldRepath(CompanionView view, double ox, double oy, double oz, long now) {
		if (!view.isNavigating() || lastRepathGameTime == Long.MIN_VALUE) {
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
		ctx.companion().stopNavigation();
	}
}
