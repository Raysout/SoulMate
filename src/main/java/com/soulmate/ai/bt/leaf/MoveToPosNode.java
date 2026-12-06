package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.MemoryKey;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.tactical.TacticalPlan;

import java.util.Optional;

/**
 * Atomic BT leaf powered by SoulMate's core 3D A* navigation engine.
 * When a goal is unreachable, consults {@code TacticalAdvisorRegistry} and delegates to any returned
 * executable tactical {@link BtNode} without hardcoding tactic-specific state machines.
 */
public final class MoveToPosNode implements BtNode {
	private static final double UNDER_TARGET_HORIZ_SQ = 2.0 * 2.0;
	private static final double MAX_NATURAL_HORIZ_REACH_SQ = 2.8 * 2.8;
	private static final long UNREACHABLE_SETTLE_TICKS = 16L;
	private static final long STUCK_NO_PROGRESS_TICKS = 60L;
	private static final double STUCK_MIN_MOVE_SQ = 0.25 * 0.25;
	private static final int MAX_TACTICAL_ATTEMPTS = 1;

	private final MemoryKey<BlockPos3i> targetKey;
	private final double reachDistance;
	private final double reachDistSq;
	private final double speed;
	private final long timeoutTicks;
	private final boolean requireLineOfSight;
	private final boolean allowThroughLeaves;
	private final boolean allowModifyTerrain;

	private long startedAtGameTime = Long.MIN_VALUE;
	private long stalledNearTicks = 0L;
	private long arrivedMismatchTicks = 0L;
	private long noProgressTicks = 0L;
	private double lastPosX = Double.NaN;
	private double lastPosY = Double.NaN;
	private double lastPosZ = Double.NaN;
	private BtNode activeTacticalNode;
	private int tacticalAttempts = 0;

	public MoveToPosNode(MemoryKey<BlockPos3i> targetKey, double reachDistance, double speed, long timeoutTicks) {
		this(targetKey, reachDistance, speed, timeoutTicks, false, false, true);
	}

	public MoveToPosNode(
			MemoryKey<BlockPos3i> targetKey,
			double reachDistance,
			double speed,
			long timeoutTicks,
			boolean requireLineOfSight,
			boolean allowThroughLeaves) {
		this(targetKey, reachDistance, speed, timeoutTicks, requireLineOfSight, allowThroughLeaves, true);
	}

	public MoveToPosNode(
			MemoryKey<BlockPos3i> targetKey,
			double reachDistance,
			double speed,
			long timeoutTicks,
			boolean requireLineOfSight,
			boolean allowThroughLeaves,
			boolean allowModifyTerrain) {
		this.targetKey = targetKey;
		this.reachDistance = reachDistance;
		this.reachDistSq = reachDistance * reachDistance;
		this.speed = speed;
		this.timeoutTicks = Math.max(20L, timeoutTicks);
		this.requireLineOfSight = requireLineOfSight;
		this.allowThroughLeaves = allowThroughLeaves;
		this.allowModifyTerrain = allowModifyTerrain;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		long now = ctx.gameTime();
		Optional<BlockPos3i> targetOpt = ctx.blackboard().get(targetKey, now);
		if (targetOpt.isEmpty()) {
			return BtStatus.FAILURE;
		}
		BlockPos3i target = targetOpt.get();
		CompanionView view = ctx.companion();

		if (isWithinNaturalReach(view, target)
				&& (!requireLineOfSight || view.hasLineOfSightToBlock(target.x(), target.y(), target.z(), allowThroughLeaves))) {
			stopTactical(ctx);
			view.stopNavigation();
			reset();
			return BtStatus.SUCCESS;
		}

		// Execute an active pluggable tactical sub-action (e.g., GatherScaffoldActionNode) before retrying A*
		if (activeTacticalNode != null) {
			BtStatus tacStatus = activeTacticalNode.tick(ctx);
			if (tacStatus == BtStatus.RUNNING) {
				return BtStatus.RUNNING;
			}
			activeTacticalNode.onStop(ctx);
			activeTacticalNode = null;
			startedAtGameTime = now;
			noProgressTicks = 0L;
			stalledNearTicks = 0L;
			return BtStatus.RUNNING;
		}

		if (startedAtGameTime == Long.MIN_VALUE) {
			startedAtGameTime = now;
		} else if (now - startedAtGameTime >= timeoutTicks) {
			view.stopNavigation();
			reset();
			return BtStatus.FAILURE;
		}

		PathStepStatus stepStatus = view.stepAStarToBlock(
				target.x(), target.y(), target.z(),
				reachDistance, speed,
				requireLineOfSight, allowThroughLeaves, allowModifyTerrain);

		if (stepStatus == PathStepStatus.UNREACHABLE) {
			if (allowModifyTerrain && tacticalAttempts < MAX_TACTICAL_ATTEMPTS) {
				Optional<TacticalPlan> planOpt = view.consultTacticalAdvisors(target);
				if (planOpt.isPresent()) {
					Optional<BtNode> actionOpt = planOpt.get().createAction();
					if (actionOpt.isPresent()) {
						tacticalAttempts++;
						activeTacticalNode = actionOpt.get();
						startedAtGameTime = now;
						noProgressTicks = 0L;
						stalledNearTicks = 0L;
						view.stopNavigation();
						return BtStatus.RUNNING;
					}
				}
			}
			view.stopNavigation();
			reset();
			return BtStatus.FAILURE;
		}

		long dt = Math.max(1L, ctx.deltaTicks());
		if (stepStatus == PathStepStatus.ARRIVED) {
			if (isWithinNaturalReach(view, target)
					&& (!requireLineOfSight || view.hasLineOfSightToBlock(target.x(), target.y(), target.z(), allowThroughLeaves))) {
				view.stopNavigation();
				reset();
				return BtStatus.SUCCESS;
			}
			arrivedMismatchTicks += dt;
			if (arrivedMismatchTicks >= 8L) {
				view.stopNavigation();
				reset();
				return BtStatus.FAILURE;
			}
		} else {
			arrivedMismatchTicks = 0L;
		}

		double dx = (target.x() + 0.5) - view.x();
		double dz = (target.z() + 0.5) - view.z();
		if (dx * dx + dz * dz <= UNDER_TARGET_HORIZ_SQ && !view.isNavigating()) {
			stalledNearTicks += dt;
			if (stalledNearTicks >= UNREACHABLE_SETTLE_TICKS) {
				view.stopNavigation();
				reset();
				return BtStatus.FAILURE;
			}
		} else {
			stalledNearTicks = 0L;
		}

		if (Double.isNaN(lastPosX)) {
			lastPosX = view.x();
			lastPosY = view.y();
			lastPosZ = view.z();
			noProgressTicks = 0L;
		} else {
			double mx = view.x() - lastPosX, my = view.y() - lastPosY, mz = view.z() - lastPosZ;
			if (mx * mx + my * my + mz * mz >= STUCK_MIN_MOVE_SQ) {
				lastPosX = view.x();
				lastPosY = view.y();
				lastPosZ = view.z();
				noProgressTicks = 0L;
			} else {
				noProgressTicks += dt;
				if (noProgressTicks >= STUCK_NO_PROGRESS_TICKS) {
					view.stopNavigation();
					reset();
					return BtStatus.FAILURE;
				}
			}
		}
		return BtStatus.RUNNING;
	}

	private boolean isWithinNaturalReach(CompanionView view, BlockPos3i target) {
		if (target.distanceSqTo(view.x(), view.eyeY(), view.z()) > reachDistSq) {
			return false;
		}
		if (reachDistance <= 2.8) {
			return true;
		}
		double hdx = (target.x() + 0.5) - view.x();
		double hdz = (target.z() + 0.5) - view.z();
		return hdx * hdx + hdz * hdz <= MAX_NATURAL_HORIZ_REACH_SQ;
	}

	private void stopTactical(BtContext ctx) {
		if (activeTacticalNode != null) {
			activeTacticalNode.onStop(ctx);
			activeTacticalNode = null;
		}
	}

	private void reset() {
		startedAtGameTime = Long.MIN_VALUE;
		stalledNearTicks = 0L;
		arrivedMismatchTicks = 0L;
		noProgressTicks = 0L;
		lastPosX = Double.NaN;
		lastPosY = Double.NaN;
		lastPosZ = Double.NaN;
		tacticalAttempts = 0;
	}

	@Override
	public void onStop(BtContext ctx) {
		stopTactical(ctx);
		reset();
		ctx.companion().stopNavigation();
	}
}
