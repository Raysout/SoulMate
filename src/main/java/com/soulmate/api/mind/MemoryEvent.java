package com.soulmate.api.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Objects;

/**
 * Single episodic memory entry recorded by sensors, impulses, or core lifecycle hooks.
 */
public record MemoryEvent(
		MemoryEventType type,
		String summary,
		long gameTime,
		int importance,
		BlockPos3i pos) {

	public MemoryEvent {
		Objects.requireNonNull(type, "type");
		summary = summary != null ? summary : "";
		importance = Math.max(1, Math.min(10, importance));
	}

	public static MemoryEvent of(MemoryEventType type, String summary, long gameTime, int importance) {
		return new MemoryEvent(type, summary, gameTime, importance, null);
	}
}
