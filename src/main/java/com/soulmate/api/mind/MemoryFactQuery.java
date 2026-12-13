package com.soulmate.api.mind;

import java.util.Locale;

public record MemoryFactQuery(String filter, int maxFacts, long nowGameTime) {
	public MemoryFactQuery {
		filter = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
		maxFacts = Math.max(1, Math.min(64, maxFacts));
	}

	public static MemoryFactQuery top(int maxFacts, long nowGameTime) {
		return new MemoryFactQuery("", maxFacts, nowGameTime);
	}

	public boolean matches(String text) {
		if (filter.isEmpty()) {
			return true;
		}
		return text != null && text.toLowerCase(Locale.ROOT).contains(filter);
	}
}
