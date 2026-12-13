package com.soulmate.core.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.api.task.TaskInstance;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * Persistent order queue for a companion.
 * Holds the active {@link TaskInstance}, pending FIFO tasks, and recent outcome summary.
 */
public final class TaskQueueComponent {
	private static final int MAX_QUEUED_TASKS = 8;

	public static final Codec<TaskInstance> TASK_INSTANCE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Identifier.CODEC.fieldOf("task_id").forGetter(TaskInstance::taskId),
			Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("params", java.util.Map.of())
					.forGetter(TaskInstance::params),
			UUIDUtil.STRING_CODEC.fieldOf("requested_by").forGetter(TaskInstance::requestedBy),
			Codec.LONG.optionalFieldOf("started_at", 0L).forGetter(TaskInstance::startedAtGameTime)
	).apply(instance, TaskInstance::new));

	public record Snapshot(
			Optional<TaskInstance> activeTask,
			List<TaskInstance> pending,
			String lastStatusMessage) {
		public static final Snapshot EMPTY = new Snapshot(Optional.empty(), List.of(), "Idle");

		public static final Codec<Snapshot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				TASK_INSTANCE_CODEC.optionalFieldOf("active_task").forGetter(Snapshot::activeTask),
				TASK_INSTANCE_CODEC.listOf().optionalFieldOf("pending", List.of()).forGetter(Snapshot::pending),
				Codec.STRING.optionalFieldOf("last_status", "Idle").forGetter(Snapshot::lastStatusMessage)
		).apply(instance, Snapshot::new));

		public static final Codec<java.util.Map<java.util.UUID, Snapshot>> MAP_CODEC =
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, CODEC);
	}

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

	public Snapshot snapshot() {
		return new Snapshot(
				Optional.ofNullable(activeTask),
				pending.isEmpty() ? List.of() : List.copyOf(pending),
				lastStatusMessage);
	}

	public void applySnapshot(Snapshot snap) {
		pending.clear();
		if (snap == null) {
			this.activeTask = null;
			this.lastStatusMessage = "Idle";
			return;
		}
		this.activeTask = snap.activeTask().orElse(null);
		if (snap.pending() != null) {
			int limit = Math.min(MAX_QUEUED_TASKS, snap.pending().size());
			for (int i = 0; i < limit; i++) {
				pending.addLast(snap.pending().get(i));
			}
		}
		this.lastStatusMessage = snap.lastStatusMessage() != null && !snap.lastStatusMessage().isBlank()
				? snap.lastStatusMessage()
				: "Idle";
	}
}
