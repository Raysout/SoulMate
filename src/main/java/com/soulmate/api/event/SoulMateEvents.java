package com.soulmate.api.event;

import com.soulmate.api.CompanionView;
import com.soulmate.api.request.RequestInstance;
import com.soulmate.api.task.TaskInstance;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Public lifecycle event hooks for SoulMate and third-party addons.
 */
public final class SoulMateEvents {
	private static final List<Consumer<CompanionView>> COMPANION_SPAWNED = new CopyOnWriteArrayList<>();
	private static final List<Consumer<CompanionView>> COMPANION_DIED = new CopyOnWriteArrayList<>();
	private static final List<BiConsumer<CompanionView, TaskInstance>> TASK_STARTED = new CopyOnWriteArrayList<>();
	private static final List<BiConsumer<CompanionView, TaskInstance>> TASK_COMPLETED = new CopyOnWriteArrayList<>();
	private static final List<BiConsumer<CompanionView, TaskInstance>> TASK_FAILED = new CopyOnWriteArrayList<>();
	private static final List<BiConsumer<CompanionView, RequestInstance>> REQUEST_HANDLED = new CopyOnWriteArrayList<>();

	private SoulMateEvents() {
	}

	public static AutoCloseable onCompanionSpawned(Consumer<CompanionView> listener) {
		Objects.requireNonNull(listener, "listener");
		COMPANION_SPAWNED.add(listener);
		return () -> COMPANION_SPAWNED.remove(listener);
	}

	public static AutoCloseable onCompanionDied(Consumer<CompanionView> listener) {
		Objects.requireNonNull(listener, "listener");
		COMPANION_DIED.add(listener);
		return () -> COMPANION_DIED.remove(listener);
	}

	public static AutoCloseable onTaskStarted(BiConsumer<CompanionView, TaskInstance> listener) {
		Objects.requireNonNull(listener, "listener");
		TASK_STARTED.add(listener);
		return () -> TASK_STARTED.remove(listener);
	}

	public static AutoCloseable onTaskCompleted(BiConsumer<CompanionView, TaskInstance> listener) {
		Objects.requireNonNull(listener, "listener");
		TASK_COMPLETED.add(listener);
		return () -> TASK_COMPLETED.remove(listener);
	}

	public static AutoCloseable onTaskFailed(BiConsumer<CompanionView, TaskInstance> listener) {
		Objects.requireNonNull(listener, "listener");
		TASK_FAILED.add(listener);
		return () -> TASK_FAILED.remove(listener);
	}

	public static AutoCloseable onRequestHandled(BiConsumer<CompanionView, RequestInstance> listener) {
		Objects.requireNonNull(listener, "listener");
		REQUEST_HANDLED.add(listener);
		return () -> REQUEST_HANDLED.remove(listener);
	}

	public static void fireCompanionSpawned(CompanionView view) {
		for (Consumer<CompanionView> listener : COMPANION_SPAWNED) {
			listener.accept(view);
		}
	}

	public static void fireCompanionDied(CompanionView view) {
		for (Consumer<CompanionView> listener : COMPANION_DIED) {
			listener.accept(view);
		}
	}

	public static void fireTaskStarted(CompanionView view, TaskInstance task) {
		for (BiConsumer<CompanionView, TaskInstance> listener : TASK_STARTED) {
			listener.accept(view, task);
		}
	}

	public static void fireTaskCompleted(CompanionView view, TaskInstance task) {
		for (BiConsumer<CompanionView, TaskInstance> listener : TASK_COMPLETED) {
			listener.accept(view, task);
		}
	}

	public static void fireTaskFailed(CompanionView view, TaskInstance task) {
		for (BiConsumer<CompanionView, TaskInstance> listener : TASK_FAILED) {
			listener.accept(view, task);
		}
	}

	public static void fireRequestHandled(CompanionView view, RequestInstance request) {
		for (BiConsumer<CompanionView, RequestInstance> listener : REQUEST_HANDLED) {
			listener.accept(view, request);
		}
	}
}
