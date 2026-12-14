package com.soulmate.ai.bt.leaf;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.request.RequestInstance;

import java.util.Optional;

/**
 * Priority 200 ActiveRequest branch: runs the active soft request's BT subtree,
 * safely preempting lower-priority orders (priority 300) and cleaning up via {@link #onStop(BtContext)}.
 */
public final class ActiveRequestBranchNode implements BtNode {
	private RequestInstance currentInstance;
	private BtNode currentSubtree;

	@Override
	public BtStatus tick(BtContext ctx) {
		Optional<ActiveRequest> activeOpt = ctx.companion().orders().activeRequest();
		if (activeOpt.isEmpty()) {
			stopCurrent(ctx);
			return BtStatus.FAILURE;
		}

		ActiveRequest active = activeOpt.get();
		if (!active.instance().equals(currentInstance)) {
			stopCurrent(ctx);
			currentInstance = active.instance();
			currentSubtree = active.subtree();
		}

		BtStatus status = currentSubtree.tick(ctx);
		if (status != BtStatus.RUNNING) {
			stopCurrent(ctx);
			if (ctx.companion().orders().activeRequest().isPresent()) {
				if (status == BtStatus.SUCCESS) {
					ctx.companion().orders().completeActiveRequest("");
				} else {
					ctx.companion().orders().failActiveRequest("");
				}
			}
		}
		return status;
	}

	private void stopCurrent(BtContext ctx) {
		if (currentSubtree != null) {
			currentSubtree.onStop(ctx);
			currentSubtree = null;
		}
		currentInstance = null;
	}

	@Override
	public void onStop(BtContext ctx) {
		stopCurrent(ctx);
	}

	@Override
	public String debugName() {
		return currentInstance != null ? "Request(" + currentInstance.requestId() + ")" : "ActiveRequestBranch";
	}
}
