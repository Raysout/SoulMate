package com.soulmate.api.mind;

import java.util.Objects;

/**
 * Persistent long-term relationship milestone saved in NBT across sessions and companion respawns.
 */
public record MilestoneRecord(String key, String detail, long gameTime) {
	public MilestoneRecord {
		Objects.requireNonNull(key, "key");
		if (key.isBlank()) {
			throw new IllegalArgumentException("Milestone key must not be blank");
		}
		detail = detail == null ? "" : detail;
	}
}
