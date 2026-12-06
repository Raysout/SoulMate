package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

public final class ReturnToOwnerNode implements BtNode {
	private static final long REPATH_INTERVAL_TICKS = 12L;

	private final double stopDistSq;
	private final double speed;
	private final long timeoutTicks;

	private long startedAtGameTime = Long.MIN_VALUE;
	private long lastRepathGameTime = Long.MIN_VALUE;

	public ReturnToOwnerNode(double stopDistance, double speed, long timeoutTicks) {
		this.stopDistSq = stopDistance * stopDistance;
		this.speed = speed;
		this.timeoutTicks = Math.max(40L, timeoutTicks);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		if (!view.isOwnerOnline() || !view.isOwnerInSameDimension()) {
			reset();
			return BtStatus.FAILURE;
		}
		if (!view.isStandingOnOwnScaffold() && view.distanceToOwnerSq() <= stopDistSq) {
			view.stopNavigation();
			reset();
			return BtStatus.SUCCESS;
		}
		long now = ctx.gameTime();
		if (startedAtGameTime == Long.MIN_VALUE) {
			startedAtGameTime = now;
		} else if (now - startedAtGameTime >= timeoutTicks) {
			view.stopNavigation();
			reset();
			return view.teleportNearOwner() ? BtStatus.SUCCESS : BtStatus.FAILURE;
		}
		if (!view.isNavigating() || lastRepathGameTime == Long.MIN_VALUE
				|| now - lastRepathGameTime >= REPATH_INTERVAL_TICKS) {
			view.navigateToOwner(speed);
			lastRepathGameTime = now;
		}
		return BtStatus.RUNNING;
	}

	private void reset() {
		startedAtGameTime = Long.MIN_VALUE;
		lastRepathGameTime = Long.MIN_VALUE;
	}

	@Override
	public void onStop(BtContext ctx) {
		reset();
		ctx.companion().stopNavigation();
	}
}
