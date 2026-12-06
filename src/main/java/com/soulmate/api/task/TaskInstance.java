package com.soulmate.api.task;

import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Concrete queued or running order issued to a companion.
 */
public record TaskInstance(
		Identifier taskId,
		Map<String, String> params,
		UUID requestedBy,
		long startedAtGameTime) {

	public TaskInstance {
		Objects.requireNonNull(taskId, "taskId");
		params = params != null ? Map.copyOf(params) : Map.of();
		Objects.requireNonNull(requestedBy, "requestedBy");
	}

	public int intParam(String key, int defaultValue, int min, int max) {
		String raw = params.get(key);
		if (raw == null || raw.isBlank()) {
			return defaultValue;
		}
		try {
			int parsed = Integer.parseInt(raw.trim());
			return Math.max(min, Math.min(max, parsed));
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}

	public String stringParam(String key, String defaultValue) {
		String raw = params.get(key);
		return (raw == null || raw.isBlank()) ? defaultValue : raw.trim();
	}
}
