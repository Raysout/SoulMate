package com.soulmate.core.component;

import com.soulmate.api.task.TaskInstance;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * Ephemeral runtime order queue for a companion.
 * Holds the active {@link TaskInstance}, pending FIFO tasks, and recent outcome summary.
 */
public final class TaskQueueComponent {
	private static final int MAX_QUEUED_TASKS = 8;

	private TaskInstance activeTask;
	private final Deque<TaskInstance> pending = new ArrayDeque<>();
	private String lastStatusMessage = "Idle";

	public Optional<TaskInstance> activeTask() {
		return Optional.ofNullable(activeTask);
	}

	public boolean enqueue(TaskInstance task) {
		if (activeTask == null) {
			activeTask = task;
			lastStatusMessage = "Running " + task.taskId();
			return true;
		}
		if (pending.size() >= MAX_QUEUED_TASKS) {
			return false;
		}
		pending.addLast(task);
		return true;
	}

	public void replaceActive(TaskInstance task) {
		pending.clear();
		activeTask = task;
		lastStatusMessage = "Running " + task.taskId();
	}

	public Optional<TaskInstance> cancelActive() {
		TaskInstance cancelled = activeTask;
		activeTask = pending.pollFirst();
		lastStatusMessage = activeTask != null ? "Running " + activeTask.taskId() : "Cancelled";
		return Optional.ofNullable(cancelled);
	}

	public void clearAll() {
		activeTask = null;
		pending.clear();
		lastStatusMessage = "Cancelled";
	}

	public Optional<TaskInstance> completeActive(String summary) {
		TaskInstance done = activeTask;
		activeTask = pending.pollFirst();
		lastStatusMessage = summary != null && !summary.isBlank() ? summary : "Completed";
		return Optional.ofNullable(done);
	}

	public Optional<TaskInstance> failActive(String reason) {
		TaskInstance failed = activeTask;
		activeTask = pending.pollFirst();
		lastStatusMessage = reason != null && !reason.isBlank() ? reason : "Failed";
		return Optional.ofNullable(failed);
	}

	public int pendingCount() {
		return pending.size();
	}

	public String lastStatusMessage() {
		return lastStatusMessage;
	}
}
