package com.soulmate.ai.mind;

import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Pure-Java bounded ring buffer of recent companion experiences.
 * Deduplicates matching events within a short window and protects high-importance memories
 * ({@code importance >= 7}) from premature FIFO eviction.
 */
public final class EpisodicMemory implements EpisodicMemoryView {
	public static final int DEFAULT_CAPACITY = 32;
	private static final long DEDUP_WINDOW_TICKS = 40L;
	private static final int HIGH_IMPORTANCE_THRESHOLD = 7;

	private final int capacity;
	private final Deque<MemoryEvent> events = new ArrayDeque<>();
	private final Consumer<MemoryEvent> onRecordListener;

	public EpisodicMemory() {
		this(DEFAULT_CAPACITY, null);
	}

	public EpisodicMemory(int capacity) {
		this(capacity, null);
	}

	public EpisodicMemory(int capacity, Consumer<MemoryEvent> onRecordListener) {
		if (capacity <= 0) {
			throw new IllegalArgumentException("capacity must be > 0");
		}
		this.capacity = capacity;
		this.onRecordListener = onRecordListener;
	}

	@Override
	public void record(MemoryEvent event) {
		Objects.requireNonNull(event, "event");
		Iterator<MemoryEvent> it = events.iterator();
		while (it.hasNext()) {
			MemoryEvent existing = it.next();
			if (event.gameTime() - existing.gameTime() > DEDUP_WINDOW_TICKS) {
				break;
			}
			if (existing.type() == event.type() && existing.summary().equals(event.summary())) {
				it.remove();
				break;
			}
		}
		events.addFirst(event);
		while (events.size() > capacity) {
			evictOne();
		}
		if (onRecordListener != null) {
			onRecordListener.accept(event);
		}
	}

	private void evictOne() {
		// Evict oldest low/normal-importance event first so critical memories (>= 7) survive longer
		Iterator<MemoryEvent> rev = events.descendingIterator();
		while (rev.hasNext()) {
			MemoryEvent candidate = rev.next();
			if (candidate.importance() < HIGH_IMPORTANCE_THRESHOLD) {
				rev.remove();
				return;
			}
		}
		events.removeLast();
	}

	@Override
	public List<MemoryEvent> recent(int limit) {
		if (limit <= 0 || events.isEmpty()) {
			return List.of();
		}
		List<MemoryEvent> result = new ArrayList<>(Math.min(limit, events.size()));
		for (MemoryEvent event : events) {
			result.add(event);
			if (result.size() >= limit) {
				break;
			}
		}
		return List.copyOf(result);
	}

	@Override
	public Optional<MemoryEvent> latestOfType(MemoryEventType type) {
		Objects.requireNonNull(type, "type");
		for (MemoryEvent event : events) {
			if (event.type() == type) {
				return Optional.of(event);
			}
		}
		return Optional.empty();
	}

	@Override
	public boolean hasRecent(MemoryEventType type, long withinTicks, long nowGameTime) {
		Objects.requireNonNull(type, "type");
		for (MemoryEvent event : events) {
			if (event.type() == type && nowGameTime - event.gameTime() <= withinTicks) {
				return true;
			}
		}
		return false;
	}

	@Override
	public int size() {
		return events.size();
	}

	public void clear() {
		events.clear();
	}

	public String compactSummary(int maxEvents) {
		if (events.isEmpty()) {
			return "none";
		}
		StringBuilder sb = new StringBuilder();
		int count = 0;
		for (MemoryEvent event : events) {
			if (count > 0) {
				sb.append("; ");
			}
			sb.append(event.type().name());
			if (!event.summary().isBlank()) {
				sb.append('(').append(event.summary()).append(')');
			}
			count++;
			if (count >= maxEvents) {
				break;
			}
		}
		return sb.toString();
	}
}
