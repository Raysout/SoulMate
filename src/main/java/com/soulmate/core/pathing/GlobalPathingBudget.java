package com.soulmate.core.pathing;

/**
 * Per-server-tick nanosecond budget shared across all active companions so A* pathfinding
 * never spikes server MSPT even with many players online.
 */
public final class GlobalPathingBudget {
	private static long remainingNanos = Long.MAX_VALUE;
	private static boolean initialized = false;

	private GlobalPathingBudget() {
	}

	public static void beginServerTick(long globalBudgetNanos) {
		initialized = true;
		remainingNanos = Math.max(0L, globalBudgetNanos);
	}

	public static long allocateForStep(long perCompanionBudgetNanos) {
		long requested = Math.max(0L, perCompanionBudgetNanos);
		if (!initialized) {
			return requested;
		}
		return Math.min(requested, remainingNanos);
	}

	public static void recordSpent(long spentNanos) {
		if (!initialized || spentNanos <= 0L) {
			return;
		}
		remainingNanos = Math.max(0L, remainingNanos - spentNanos);
	}

	public static long remainingNanos() {
		return remainingNanos;
	}

	public static void reset() {
		initialized = false;
		remainingNanos = Long.MAX_VALUE;
	}
}
