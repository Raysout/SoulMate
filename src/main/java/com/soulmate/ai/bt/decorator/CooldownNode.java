package com.soulmate.ai.bt.decorator;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Prevents a child node from executing again until {@code cooldownTicks} of game time have elapsed.
 */
public final class CooldownNode implements BtNode {
	private final BtNode child;
	private final long cooldownTicks;
	private long readyAtGameTime = Long.MIN_VALUE;
	private boolean running = false;

	public CooldownNode(BtNode child, long cooldownTicks) {
		this.child = child;
		this.cooldownTicks = Math.max(0L, cooldownTicks);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		if (!running && ctx.gameTime() < readyAtGameTime) {
			return BtStatus.FAILURE;
		}
		BtStatus status = child.tick(ctx);
		if (status == BtStatus.RUNNING) {
			running = true;
			return BtStatus.RUNNING;
		}
		running = false;
		child.onStop(ctx);
		if (status == BtStatus.SUCCESS) {
			readyAtGameTime = ctx.gameTime() + cooldownTicks;
		}
		return status;
	}

	@Override
	public void onStop(BtContext ctx) {
		if (running) {
			child.onStop(ctx);
			running = false;
		}
	}

	@Override
	public String debugName() {
		return "Cooldown(" + child.debugName() + ")";
	}
}
