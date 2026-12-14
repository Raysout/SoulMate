package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

public final class ReturnToOwnerNode implements BtNode {
	private static final long REPATH_INTERVAL_TICKS = 10L;
	private static final double MIN_DELIVERY_RADIUS = 2.8;
	private static final double CLOSE_STALL_RADIUS_SQ = 3.2 * 3.2;
	private static final long CLOSE_STALL_FINISH_TICKS = 12L;

	private final double stopDistSq;
	private final double speed;
	private final long timeoutTicks;

	private long startedAtGameTime = Long.MIN_VALUE;
	private long lastRepathGameTime = Long.MIN_VALUE;
	private long closeStallTicks = 0L;

	public ReturnToOwnerNode(double stopDistance, double speed, long timeoutTicks) {
		double effectiveStop = Math.max(stopDistance, MIN_DELIVERY_RADIUS);
		this.stopDistSq = effectiveStop * effectiveStop;
		this.speed = speed;
		this.timeoutTicks = Math.max(40L, timeoutTicks);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		if (!view.social().isOwnerOnline() || !view.social().isOwnerInSameDimension()) {
			reset();
			return BtStatus.FAILURE;
		}
		double distSq = view.social().distanceToOwnerSq();
		if (!view.isStandingOnOwnScaffold() && distSq <= stopDistSq) {
			view.motor().stop();
			reset();
			return BtStatus.SUCCESS;
		}
		// Never stand frozen right in front of the owner if A* already stopped within comfortable toss distance
		if (!view.isStandingOnOwnScaffold() && distSq <= CLOSE_STALL_RADIUS_SQ && !view.motor().isNavigating()) {
			closeStallTicks += Math.max(1L, ctx.deltaTicks());
			if (closeStallTicks >= CLOSE_STALL_FINISH_TICKS) {
				view.motor().stop();
				reset();
				return BtStatus.SUCCESS;
			}
		} else {
			closeStallTicks = 0L;
		}
		long now = ctx.gameTime();
		if (startedAtGameTime == Long.MIN_VALUE) {
			startedAtGameTime = now;
		} else if (now - startedAtGameTime >= timeoutTicks) {
			view.motor().stop();
			reset();
			return view.motor().teleportNearOwner() ? BtStatus.SUCCESS : BtStatus.FAILURE;
		}
		if (!view.motor().isNavigating() || lastRepathGameTime == Long.MIN_VALUE
				|| now - lastRepathGameTime >= REPATH_INTERVAL_TICKS) {
			view.motor().navigateToOwner(speed);
			lastRepathGameTime = now;
		}
		return BtStatus.RUNNING;
	}

	private void reset() {
		startedAtGameTime = Long.MIN_VALUE;
		lastRepathGameTime = Long.MIN_VALUE;
		closeStallTicks = 0L;
	}

	@Override
	public void onStop(BtContext ctx) {
		reset();
		ctx.companion().motor().stop();
	}
}
