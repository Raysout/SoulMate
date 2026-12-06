package com.soulmate.ai.bt.composite;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

import java.util.List;

public final class ParallelNode implements BtNode {
	public enum Policy {
		REQUIRE_ALL_SUCCESS,
		REQUIRE_ONE_SUCCESS
	}

	private final List<BtNode> children;
	private final Policy policy;
	private final boolean[] runningFlags;

	public ParallelNode(List<BtNode> children, Policy policy) {
		this.children = List.copyOf(children);
		this.policy = policy;
		this.runningFlags = new boolean[this.children.size()];
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		int successCount = 0;
		int failureCount = 0;

		for (int i = 0; i < children.size(); i++) {
			BtNode child = children.get(i);
			BtStatus status = child.tick(ctx);
			if (status == BtStatus.RUNNING) {
				runningFlags[i] = true;
			} else {
				if (runningFlags[i]) {
					child.onStop(ctx);
					runningFlags[i] = false;
				}
				if (status == BtStatus.SUCCESS) {
					successCount++;
				} else {
					failureCount++;
				}
			}
		}

		if (policy == Policy.REQUIRE_ALL_SUCCESS) {
			if (failureCount > 0) {
				stopRunningChildren(ctx);
				return BtStatus.FAILURE;
			}
			if (successCount == children.size()) {
				return BtStatus.SUCCESS;
			}
			return BtStatus.RUNNING;
		} else {
			if (successCount > 0) {
				stopRunningChildren(ctx);
				return BtStatus.SUCCESS;
			}
			if (failureCount == children.size()) {
				return BtStatus.FAILURE;
			}
			return BtStatus.RUNNING;
		}
	}

	@Override
	public void onStop(BtContext ctx) {
		stopRunningChildren(ctx);
	}

	private void stopRunningChildren(BtContext ctx) {
		for (int i = 0; i < children.size(); i++) {
			if (runningFlags[i]) {
				children.get(i).onStop(ctx);
				runningFlags[i] = false;
			}
		}
	}
}
