package com.soulmate.ai.bt.composite;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

import java.util.List;

public final class SequenceNode implements BtNode {
	private final List<BtNode> children;
	private int currentIndex = 0;

	public SequenceNode(List<BtNode> children) {
		this.children = List.copyOf(children);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		while (currentIndex < children.size()) {
			BtNode child = children.get(currentIndex);
			BtStatus status = child.tick(ctx);
			if (status == BtStatus.RUNNING) {
				return BtStatus.RUNNING;
			}
			child.onStop(ctx);
			if (status == BtStatus.FAILURE) {
				currentIndex = 0;
				return BtStatus.FAILURE;
			}
			currentIndex++;
		}
		currentIndex = 0;
		return BtStatus.SUCCESS;
	}

	@Override
	public void onStop(BtContext ctx) {
		if (currentIndex < children.size()) {
			children.get(currentIndex).onStop(ctx);
		}
		currentIndex = 0;
	}
}
