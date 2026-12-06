package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.MemoryKey;
import com.soulmate.api.pathing.PathStepStatus;

import java.util.Optional;

/**
 * Atomic BT leaf powered by SoulMate's core 3D A* navigation engine.
 * Navigates within eye-height {@code reachDistance} of a target {@link BlockPos3i} stored in Blackboard,
 * supporting doors, buttons/levers, fence gates (closing behind), jumping, swimming, bridging, pillaring, and digging.
 */
public final class MoveToPosNode implements BtNode {
	private static final double UNDER_TARGET_HORIZ_SQ = 2.0 * 2.0;
	private static final double MAX_NATURAL_HORIZ_REACH_SQ = 2.8 * 2.8;
	private static final long UNREACHABLE_SETTLE_TICKS = 16L;
	private static final long STUCK_NO_PROGRESS_TICKS = 60L;
	private static final double STUCK_MIN_MOVE_SQ = 0.25 * 0.25;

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

		// Measure reach from eye position (vertical reach up to 4.8) AND walk close horizontally (<= 2.8) like a real player.
		if (isWithinNaturalReach(view, target)
				&& (!requireLineOfSight || view.hasLineOfSightToBlock(target.x(), target.y(), target.z(), allowThroughLeaves))) {
			view.stopNavigation();
			reset();
			return BtStatus.SUCCESS;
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
			// Never deadlock frozen if A* reported ARRIVED while live eye-LOS/reach slightly disagrees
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

		// Watchdog: abort cleanly if stuck making no physical movement progress (gives extra leeway when breaking/bridging)
		if (Double.isNaN(lastPosX)) {
			lastPosX = view.x();
			lastPosY = view.y();
			lastPosZ = view.z();
			noProgressTicks = 0L;
		} else {
			double mx = view.x() - lastPosX;
			double my = view.y() - lastPosY;
			double mz = view.z() - lastPosZ;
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

	private void reset() {
		startedAtGameTime = Long.MIN_VALUE;
		stalledNearTicks = 0L;
		arrivedMismatchTicks = 0L;
		noProgressTicks = 0L;
		lastPosX = Double.NaN;
		lastPosY = Double.NaN;
		lastPosZ = Double.NaN;
	}

	@Override
	public void onStop(BtContext ctx) {
		reset();
		ctx.companion().stopNavigation();
	}
}
