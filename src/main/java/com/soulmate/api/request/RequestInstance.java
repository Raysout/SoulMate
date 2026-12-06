package com.soulmate.api.request;

import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable runtime instance of a soft contextual request submitted by the companion's owner.
 */
public record RequestInstance(
		Identifier requestId,
		Map<String, String> params,
		UUID requesterUuid,
		long createdAtGameTime) {

	public RequestInstance {
		Objects.requireNonNull(requestId, "requestId");
		Objects.requireNonNull(requesterUuid, "requesterUuid");
		params = params != null ? Map.copyOf(params) : Map.of();
	}

	public String param(String key, String fallback) {
		String val = params.get(key);
		return val != null && !val.isBlank() ? val : fallback;
	}

	public int intParam(String key, int fallback, int min, int max) {
		String raw = params.get(key);
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		try {
			int parsed = Integer.parseInt(raw.trim());
			return Math.max(min, Math.min(max, parsed));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}
}
