package com.soulmate.ai.bt.decorator;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Fails and cleanly stops a child node if it stays RUNNING longer than {@code maxTicks} of game time.
 */
public final class TimeoutNode implements BtNode {
	private final BtNode child;
	private final long maxTicks;
	private long startedAtGameTime = Long.MIN_VALUE;

	public TimeoutNode(BtNode child, long maxTicks) {
		this.child = child;
		this.maxTicks = Math.max(1L, maxTicks);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		if (startedAtGameTime == Long.MIN_VALUE) {
			startedAtGameTime = ctx.gameTime();
		} else if (ctx.gameTime() - startedAtGameTime >= maxTicks) {
			child.onStop(ctx);
			startedAtGameTime = Long.MIN_VALUE;
			return BtStatus.FAILURE;
		}

		BtStatus status = child.tick(ctx);
		if (status != BtStatus.RUNNING) {
			child.onStop(ctx);
			startedAtGameTime = Long.MIN_VALUE;
		}
		return status;
	}

	@Override
	public void onStop(BtContext ctx) {
		if (startedAtGameTime != Long.MIN_VALUE) {
			child.onStop(ctx);
			startedAtGameTime = Long.MIN_VALUE;
		}
	}

	@Override
	public String debugName() {
		return "Timeout(" + child.debugName() + ")";
	}
}
