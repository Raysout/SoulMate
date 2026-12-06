package com.soulmate.registry;

import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.task.TaskParamSpec;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Central Registry-First catalog for all "Ask" (Попросить) contextual request handlers.
 */
public final class RequestHandlerRegistry {
	private final Map<Identifier, CompanionRequestHandler> handlers = new LinkedHashMap<>();

	public void register(CompanionRequestHandler handler) {
		Objects.requireNonNull(handler, "handler");
		if (handlers.containsKey(handler.id())) {
			throw new IllegalArgumentException("Duplicate CompanionRequestHandler id: " + handler.id());
		}
		handlers.put(handler.id(), handler);
	}

	public Optional<CompanionRequestHandler> get(Identifier id) {
		return Optional.ofNullable(handlers.get(id));
	}

	public List<CompanionRequestHandler> all() {
		return List.copyOf(handlers.values());
	}

	public int size() {
		return handlers.size();
	}

	/**
	 * Generates a compact request catalog description for Stage 6 AI prompts.
	 */
	public String buildAiRequestSchemaSummary() {
		StringBuilder sb = new StringBuilder();
		for (CompanionRequestHandler handler : handlers.values()) {
			if (!sb.isEmpty()) {
				sb.append('\n');
			}
			sb.append(handler.id()).append(" (").append(handler.displayName()).append("): ")
					.append(handler.description());
			List<TaskParamSpec> params = handler.parameters();
			if (!params.isEmpty()) {
				sb.append(" | params: ");
				for (int i = 0; i < params.size(); i++) {
					if (i > 0) {
						sb.append(", ");
					}
					TaskParamSpec p = params.get(i);
					sb.append(p.name()).append(':').append(p.type().name().toLowerCase())
							.append("(default=").append(p.defaultValue()).append(')');
				}
			}
		}
		return sb.toString();
	}
}
