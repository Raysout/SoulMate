package com.soulmate.ai.bt.decorator;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

public final class RepeatUntilNode implements BtNode {
	private final BtNode child;
	private final BtStatus targetStatus;
	private final int maxIterations;
	private int iterations = 0;

	public RepeatUntilNode(BtNode child, BtStatus targetStatus, int maxIterations) {
		this.child = child;
		this.targetStatus = targetStatus;
		this.maxIterations = Math.max(1, maxIterations);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		BtStatus status = child.tick(ctx);
		if (status == BtStatus.RUNNING) {
			return BtStatus.RUNNING;
		}
		child.onStop(ctx);
		if (status == targetStatus) {
			iterations = 0;
			return BtStatus.SUCCESS;
		}
		iterations++;
		if (iterations >= maxIterations) {
			iterations = 0;
			return BtStatus.FAILURE;
		}
		return BtStatus.RUNNING;
	}

	@Override
	public void onStop(BtContext ctx) {
		child.onStop(ctx);
		iterations = 0;
	}

	@Override
	public String debugName() {
		return "RepeatUntil(" + child.debugName() + ")";
	}
}
