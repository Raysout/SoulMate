package com.soulmate.api.request;

import com.soulmate.api.task.TaskParamSpec;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry-First contract for a soft contextual "Ask" (Попросить) scenario.
 * Single source of truth for UI generation, BT evaluation, and Stage 6 AI Tool Schema.
 */
public interface CompanionRequestHandler {
	Identifier id();

	String displayName();

	String description();

	List<TaskParamSpec> parameters();

	default Map<String, String> normalizeParams(Map<String, String> rawParams) {
		Map<String, String> normalized = new LinkedHashMap<>();
		for (TaskParamSpec spec : parameters()) {
			String raw = rawParams != null ? rawParams.get(spec.name()) : null;
			normalized.put(spec.name(), spec.normalize(raw));
		}
		return Map.copyOf(normalized);
	}

	RequestResult evaluate(RequestContext ctx);
}
