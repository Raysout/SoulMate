package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.MemoryKey;

import java.util.Optional;

/**
 * Atomic BT leaf: navigates within {@code reachDistance} of a target {@link BlockPos3i} stored in Blackboard.
 */
public final class MoveToPosNode implements BtNode {
	private static final long REPATH_INTERVAL_TICKS = 16L;
	private static final double UNDER_TARGET_HORIZ_SQ = 2.0 * 2.0;
	private static final long UNREACHABLE_SETTLE_TICKS = 16L;

	private final MemoryKey<BlockPos3i> targetKey;
	private final double reachDistSq;
	private final double speed;
	private final long timeoutTicks;

	private long startedAtGameTime = Long.MIN_VALUE;
	private long lastRepathGameTime = Long.MIN_VALUE;
	private long stalledNearTicks = 0L;

	public MoveToPosNode(MemoryKey<BlockPos3i> targetKey, double reachDistance, double speed, long timeoutTicks) {
		this.targetKey = targetKey;
		this.reachDistSq = reachDistance * reachDistance;
		this.speed = speed;
		this.timeoutTicks = Math.max(20L, timeoutTicks);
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

		// Measure reach from eye position (just like Minecraft player reach), so overhead logs/blocks are reachable.
		if (target.distanceSqTo(view.x(), view.eyeY(), view.z()) <= reachDistSq) {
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

		double dx = (target.x() + 0.5) - view.x();
		double dz = (target.z() + 0.5) - view.z();
		if (dx * dx + dz * dz <= UNDER_TARGET_HORIZ_SQ && !view.isNavigating()) {
			stalledNearTicks += Math.max(1L, ctx.deltaTicks());
			if (stalledNearTicks >= UNREACHABLE_SETTLE_TICKS) {
				view.stopNavigation();
				reset();
				return BtStatus.FAILURE;
			}
		} else {
			stalledNearTicks = 0L;
		}

		if (!view.isNavigating() || lastRepathGameTime == Long.MIN_VALUE
				|| now - lastRepathGameTime >= REPATH_INTERVAL_TICKS) {
			view.navigateTo(target.x() + 0.5, target.y(), target.z() + 0.5, speed);
			lastRepathGameTime = now;
		}
		return BtStatus.RUNNING;
	}

	private void reset() {
		startedAtGameTime = Long.MIN_VALUE;
		lastRepathGameTime = Long.MIN_VALUE;
		stalledNearTicks = 0L;
	}

	@Override
	public void onStop(BtContext ctx) {
		reset();
		ctx.companion().stopNavigation();
	}
}
