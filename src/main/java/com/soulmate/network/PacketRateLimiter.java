package com.soulmate.network;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player sliding-window rate limiter for SoulMate C2S network payloads.
 */
public final class PacketRateLimiter {
	public enum Category {
		SKIN_UPLOAD(2, 10_000_000_000L),
		SKIN_REQUEST(10, 5_000_000_000L),
		DIALOGUE(6, 10_000_000_000L),
		GENERAL(20, 2_000_000_000L);

		final int maxPermits;
		final long windowNanos;

		Category(int maxPermits, long windowNanos) {
			this.maxPermits = maxPermits;
			this.windowNanos = windowNanos;
		}
	}

	private record Key(UUID playerId, Category category) {
	}

	private static final Map<Key, ArrayDeque<Long>> WINDOWS = new ConcurrentHashMap<>();

	private PacketRateLimiter() {
	}

	public static boolean allow(UUID playerId, Category category) {
		return allow(playerId, category, System.nanoTime());
	}

	public static boolean allow(UUID playerId, Category category, long nowNanos) {
		if (playerId == null || category == null) {
			return false;
		}
		ArrayDeque<Long> timestamps = WINDOWS.computeIfAbsent(new Key(playerId, category), k -> new ArrayDeque<>());
		synchronized (timestamps) {
			long cutoff = nowNanos - category.windowNanos;
			while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
				timestamps.pollFirst();
			}
			if (timestamps.size() >= category.maxPermits) {
				return false;
			}
			timestamps.addLast(nowNanos);
			return true;
		}
	}

	public static void clearPlayer(UUID playerId) {
		if (playerId == null) {
			return;
		}
		for (Category c : Category.values()) {
			WINDOWS.remove(new Key(playerId, c));
		}
	}

	public static void clearAll() {
		WINDOWS.clear();
	}
}
