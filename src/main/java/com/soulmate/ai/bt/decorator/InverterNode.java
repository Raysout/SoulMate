package com.soulmate.ai.bt.decorator;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

public final class InverterNode implements BtNode {
	private final BtNode child;

	public InverterNode(BtNode child) {
		this.child = child;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		BtStatus status = child.tick(ctx);
		return switch (status) {
			case SUCCESS -> BtStatus.FAILURE;
			case FAILURE -> BtStatus.SUCCESS;
			case RUNNING -> BtStatus.RUNNING;
		};
	}

	@Override
	public void onStop(BtContext ctx) {
		child.onStop(ctx);
	}

	@Override
	public String debugName() {
		return "Invert(" + child.debugName() + ")";
	}
}
