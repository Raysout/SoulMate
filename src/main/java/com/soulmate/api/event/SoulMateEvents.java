package com.soulmate.api.event;

import com.soulmate.api.CompanionView;
import com.soulmate.api.request.RequestInstance;
import com.soulmate.api.task.TaskInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * Public lifecycle &amp; cancellable pre-hook event bus for SoulMate and third-party addons (API v1.0).
 * Every listener invocation is isolated in {@code try/catch} so a faulty addon never breaks core execution.
 */
public final class SoulMateEvents {
	private static final Logger LOGGER = LoggerFactory.getLogger("soulmate/events");

	private static final List<Consumer<CompanionView>> COMPANION_SPAWNED = new CopyOnWriteArrayList<>();
	private static final List<Consumer<CompanionView>> COMPANION_DIED = new CopyOnWriteArrayList<>();
	private static final List<BiPredicate<CompanionView, TaskInstance>> BEFORE_TASK_START = new CopyOnWriteArrayList<>();
	private static final List<BiConsumer<CompanionView, TaskInstance>> TASK_STARTED = new CopyOnWriteArrayList<>();
	private static final List<BiConsumer<CompanionView, TaskInstance>> TASK_COMPLETED = new CopyOnWriteArrayList<>();
	private static final List<BiConsumer<CompanionView, TaskInstance>> TASK_FAILED = new CopyOnWriteArrayList<>();
	private static final List<BiPredicate<CompanionView, RequestInstance>> BEFORE_REQUEST_EVALUATE = new CopyOnWriteArrayList<>();
	private static final List<BiConsumer<CompanionView, RequestInstance>> REQUEST_HANDLED = new CopyOnWriteArrayList<>();
	private static final List<BiPredicate<CompanionView, String>> BEFORE_DIALOGUE_TURN = new CopyOnWriteArrayList<>();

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

	/**
	 * Cancellable pre-hook fired before an order starts. Return {@code false} to cancel the order.
	 */
	public static AutoCloseable onBeforeTaskStart(BiPredicate<CompanionView, TaskInstance> listener) {
		Objects.requireNonNull(listener, "listener");
		BEFORE_TASK_START.add(listener);
		return () -> BEFORE_TASK_START.remove(listener);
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

	/**
	 * Cancellable pre-hook fired before a soft request is evaluated. Return {@code false} to cancel it.
	 */
	public static AutoCloseable onBeforeRequestEvaluate(BiPredicate<CompanionView, RequestInstance> listener) {
		Objects.requireNonNull(listener, "listener");
		BEFORE_REQUEST_EVALUATE.add(listener);
		return () -> BEFORE_REQUEST_EVALUATE.remove(listener);
	}

	public static AutoCloseable onRequestHandled(BiConsumer<CompanionView, RequestInstance> listener) {
		Objects.requireNonNull(listener, "listener");
		REQUEST_HANDLED.add(listener);
		return () -> REQUEST_HANDLED.remove(listener);
	}

	/**
	 * Cancellable pre-hook fired before a player dialogue turn is dispatched to a {@code DialogueProvider}.
	 * Return {@code false} to cancel the turn.
	 */
	public static AutoCloseable onBeforeDialogueTurn(BiPredicate<CompanionView, String> listener) {
		Objects.requireNonNull(listener, "listener");
		BEFORE_DIALOGUE_TURN.add(listener);
		return () -> BEFORE_DIALOGUE_TURN.remove(listener);
	}

	public static void fireCompanionSpawned(CompanionView view) {
		fireSafe(COMPANION_SPAWNED, view, "COMPANION_SPAWNED");
	}

	public static void fireCompanionDied(CompanionView view) {
		fireSafe(COMPANION_DIED, view, "COMPANION_DIED");
	}

	public static boolean fireBeforeTaskStart(CompanionView view, TaskInstance task) {
		return firePreHook(BEFORE_TASK_START, view, task, "BEFORE_TASK_START");
	}

	public static void fireTaskStarted(CompanionView view, TaskInstance task) {
		fireSafeBi(TASK_STARTED, view, task, "TASK_STARTED");
	}

	public static void fireTaskCompleted(CompanionView view, TaskInstance task) {
		fireSafeBi(TASK_COMPLETED, view, task, "TASK_COMPLETED");
	}

	public static void fireTaskFailed(CompanionView view, TaskInstance task) {
		fireSafeBi(TASK_FAILED, view, task, "TASK_FAILED");
	}

	public static boolean fireBeforeRequestEvaluate(CompanionView view, RequestInstance request) {
		return firePreHook(BEFORE_REQUEST_EVALUATE, view, request, "BEFORE_REQUEST_EVALUATE");
	}

	public static void fireRequestHandled(CompanionView view, RequestInstance request) {
		fireSafeBi(REQUEST_HANDLED, view, request, "REQUEST_HANDLED");
	}

	public static boolean fireBeforeDialogueTurn(CompanionView view, String playerMessage) {
		return firePreHook(BEFORE_DIALOGUE_TURN, view, playerMessage, "BEFORE_DIALOGUE_TURN");
	}

	private static <T> void fireSafe(List<Consumer<T>> listeners, T arg, String eventName) {
		for (Consumer<T> listener : listeners) {
			try {
				listener.accept(arg);
			} catch (Throwable t) {
				LOGGER.error("Uncaught exception in SoulMateEvents.{} listener", eventName, t);
			}
		}
	}

	private static <A, B> void fireSafeBi(List<BiConsumer<A, B>> listeners, A a, B b, String eventName) {
		for (BiConsumer<A, B> listener : listeners) {
			try {
				listener.accept(a, b);
			} catch (Throwable t) {
				LOGGER.error("Uncaught exception in SoulMateEvents.{} listener", eventName, t);
			}
		}
	}

	private static <A, B> boolean firePreHook(List<BiPredicate<A, B>> listeners, A a, B b, String eventName) {
		for (BiPredicate<A, B> listener : listeners) {
			try {
				if (!listener.test(a, b)) {
					return false;
				}
			} catch (Throwable t) {
				LOGGER.error("Uncaught exception in SoulMateEvents.{} pre-hook", eventName, t);
			}
		}
		return true;
	}
}
