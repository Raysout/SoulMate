package com.soulmate.api.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Objects;

/**
 * Instantaneous cognitive event dispatched through {@code BrainEventBus} to lightweight {@link ReactionRule}s.
 */
public record BrainEvent(
		MemoryEventType type,
		String detail,
		long gameTime,
		BlockPos3i pos) {

	public BrainEvent {
		Objects.requireNonNull(type, "type");
		detail = detail != null ? detail : "";
	}

	public static BrainEvent of(MemoryEventType type, String detail, long gameTime) {
		return new BrainEvent(type, detail, gameTime, null);
	}
}
