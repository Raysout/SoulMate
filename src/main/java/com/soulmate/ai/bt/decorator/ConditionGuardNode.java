package com.soulmate.ai.bt.decorator;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

import java.util.function.Predicate;

public final class ConditionGuardNode implements BtNode {
	private final Predicate<BtContext> predicate;
	private final BtNode child;
	private boolean running = false;

	public ConditionGuardNode(Predicate<BtContext> predicate, BtNode child) {
		this.predicate = predicate;
		this.child = child;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		if (!predicate.test(ctx)) {
			if (running) {
				child.onStop(ctx);
				running = false;
			}
			return BtStatus.FAILURE;
		}
		BtStatus status = child.tick(ctx);
		running = (status == BtStatus.RUNNING);
		if (!running) {
			child.onStop(ctx);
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
		return "Guard(" + child.debugName() + ")";
	}
}
