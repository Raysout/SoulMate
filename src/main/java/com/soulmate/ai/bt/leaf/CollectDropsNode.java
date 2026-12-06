package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.pathing.PathStepStatus;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Atomic BT leaf that physically walks to nearby dropped items and picks them up at realistic touch range
 * instead of teleporting drops from afar. Handles falling drops (e.g., treetop logs) and scaffold descent cleanly.
 */
public final class CollectDropsNode implements BtNode {
	private static final double TOUCH_PICKUP_RADIUS = 1.65;
	private static final double ARRIVED_HORIZ_SQ = 1.60 * 1.60;
	private static final double NAV_REACH = 1.30;
	private static final long WAIT_FOR_FALL_TICKS = 24L;
	private static final long PER_DROP_TIMEOUT_TICKS = 75L;

	private final double searchRadius;
	private final String optionalItemSpec;
	private final double speed;
	private final long timeoutTicks;

	private final Set<BlockPos3i> unreachableDrops = new HashSet<>();
	private BlockPos3i activeDropPos;
	private long startedAtGameTime = Long.MIN_VALUE;
	private long waitingAtDropTicks = 0L;
	private long moveToDropTicks = 0L;

	public CollectDropsNode(double searchRadius, String optionalItemSpec, double speed, long timeoutTicks) {
		this.searchRadius = Math.max(2.0, searchRadius);
		this.optionalItemSpec = optionalItemSpec != null ? optionalItemSpec : "";
		this.speed = speed;
		this.timeoutTicks = Math.max(20L, timeoutTicks);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		long now = ctx.gameTime();
		long dt = Math.max(1L, ctx.deltaTicks());

		if (startedAtGameTime == Long.MIN_VALUE) {
			startedAtGameTime = now;
		} else if (now - startedAtGameTime >= timeoutTicks) {
			view.stopNavigation();
			reset();
			return BtStatus.SUCCESS;
		}

		// Always pick up anything already within natural touch range right beside the companion's feet
		view.pickupNearbyItems(TOUCH_PICKUP_RADIUS);

		Optional<BlockPos3i> dropOpt = view.findNearestCollectibleDrop(searchRadius, optionalItemSpec, unreachableDrops);
		if (dropOpt.isEmpty()) {
			view.stopNavigation();
			reset();
			return BtStatus.SUCCESS;
		}

		BlockPos3i dropPos = dropOpt.get();
		if (!dropPos.equals(activeDropPos)) {
			activeDropPos = dropPos;
			waitingAtDropTicks = 0L;
			moveToDropTicks = 0L;
		}

		double dx = (dropPos.x() + 0.5) - view.x();
		double dz = (dropPos.z() + 0.5) - view.z();
		double dy = Math.abs(dropPos.y() - view.y());
		if (dx * dx + dz * dz <= ARRIVED_HORIZ_SQ && dy <= 1.8) {
			view.stopNavigation();
			view.pickupNearbyItems(TOUCH_PICKUP_RADIUS);
			waitingAtDropTicks += dt;
			if (waitingAtDropTicks >= WAIT_FOR_FALL_TICKS) {
				// Item stayed out of reach (e.g., resting high on leaves) — skip cleanly
				unreachableDrops.add(dropPos);
				activeDropPos = null;
				waitingAtDropTicks = 0L;
			}
			return BtStatus.RUNNING;
		}

		// Allow dismantling own scaffold if descending from a tall tree to collect fallen logs at the base
		boolean allowModify = view.isStandingOnOwnScaffold();
		PathStepStatus status = view.stepAStarToBlock(
				dropPos.x(), dropPos.y(), dropPos.z(),
				NAV_REACH, speed,
				false, true, allowModify);
		moveToDropTicks += dt;
		if (status == PathStepStatus.UNREACHABLE || moveToDropTicks >= PER_DROP_TIMEOUT_TICKS) {
			unreachableDrops.add(dropPos);
			activeDropPos = null;
			moveToDropTicks = 0L;
			view.stopNavigation();
		}
		return BtStatus.RUNNING;
	}

	private void reset() {
		unreachableDrops.clear();
		activeDropPos = null;
		startedAtGameTime = Long.MIN_VALUE;
		waitingAtDropTicks = 0L;
		moveToDropTicks = 0L;
	}

	@Override
	public void onStop(BtContext ctx) {
		reset();
		ctx.companion().stopNavigation();
	}
}
