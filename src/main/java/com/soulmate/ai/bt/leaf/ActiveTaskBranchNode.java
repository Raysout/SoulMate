package com.soulmate.ai.bt.leaf;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.registry.CompanionTaskRegistry;

import java.util.Optional;

/**
 * Priority 300 ActiveTask branch: dynamically builds and runs the BT subtree for the companion's
 * current {@link TaskInstance} via {@link CompanionTaskRegistry} — zero hardcoded task switches.
 */
public final class ActiveTaskBranchNode implements BtNode {
	private final CompanionTaskRegistry taskRegistry;

	private TaskInstance currentTask;
	private BtNode currentSubtree;

	public ActiveTaskBranchNode(CompanionTaskRegistry taskRegistry) {
		this.taskRegistry = taskRegistry;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		Optional<TaskInstance> activeOpt = ctx.companion().orders().activeTask();
		if (activeOpt.isEmpty()) {
			stopCurrent(ctx);
			return BtStatus.FAILURE;
		}

		TaskInstance active = activeOpt.get();
		if (!active.equals(currentTask)) {
			stopCurrent(ctx);
			Optional<BtNode> built = taskRegistry.buildSubtree(active);
			if (built.isEmpty()) {
				ctx.companion().orders().failActiveTask("Unknown task: " + active.taskId());
				return BtStatus.FAILURE;
			}
			currentTask = active;
			currentSubtree = built.get();
		}

		BtStatus status = currentSubtree.tick(ctx);
		if (status != BtStatus.RUNNING) {
			stopCurrent(ctx);
		}
		return status;
	}

	private void stopCurrent(BtContext ctx) {
		if (currentSubtree != null) {
			currentSubtree.onStop(ctx);
			currentSubtree = null;
		}
		currentTask = null;
	}

	@Override
	public void onStop(BtContext ctx) {
		stopCurrent(ctx);
	}

	@Override
	public void onPause(BtContext ctx) {
		if (currentSubtree != null) {
			currentSubtree.onPause(ctx);
		}
	}

	@Override
	public String debugName() {
		return currentTask != null ? "Task(" + currentTask.taskId() + ")" : "ActiveTaskBranch";
	}
}
