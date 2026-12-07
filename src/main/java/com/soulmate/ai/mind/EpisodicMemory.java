package com.soulmate.ai.mind;

import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Pure-Java bounded ring buffer of recent companion experiences.
 * Automatically deduplicates back-to-back identical events within a short window to stay concise
 * for both offline behavior decisions and future LLM dialogue prompts.
 */
public final class EpisodicMemory implements EpisodicMemoryView {
	public static final int DEFAULT_CAPACITY = 16;
	private static final long DEDUP_WINDOW_TICKS = 40L;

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
		MemoryEvent latest = events.peekFirst();
		if (latest != null
				&& latest.type() == event.type()
				&& latest.summary().equals(event.summary())
				&& event.gameTime() - latest.gameTime() <= DEDUP_WINDOW_TICKS) {
			// Refresh timestamp/importance of the duplicate without wasting a slot
			events.pollFirst();
			events.addFirst(event);
			if (onRecordListener != null) {
				onRecordListener.accept(event);
			}
			return;
		}
		events.addFirst(event);
		while (events.size() > capacity) {
			events.removeLast();
		}
		if (onRecordListener != null) {
			onRecordListener.accept(event);
		}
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
