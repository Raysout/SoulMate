package com.soulmate.registry;

import com.soulmate.api.bt.BtNode;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.task.TaskParamSpec;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Central Registry-First source of truth for all companion orders (BT + UI + Skills + AI Tool Schema).
 */
public final class CompanionTaskRegistry {
	private final Map<Identifier, CompanionTaskDefinition> tasks = new LinkedHashMap<>();

	public void register(CompanionTaskDefinition definition) {
		Objects.requireNonNull(definition, "definition");
		if (tasks.containsKey(definition.id())) {
			throw new IllegalArgumentException("Duplicate CompanionTaskDefinition id: " + definition.id());
		}
		tasks.put(definition.id(), definition);
	}

	public Optional<CompanionTaskDefinition> get(Identifier id) {
		return Optional.ofNullable(tasks.get(id));
	}

	public List<CompanionTaskDefinition> all() {
		return List.copyOf(tasks.values());
	}

	public Optional<BtNode> buildSubtree(TaskInstance instance) {
		CompanionTaskDefinition def = tasks.get(instance.taskId());
		return def != null ? Optional.of(def.buildSubtree(instance)) : Optional.empty();
	}

	/**
	 * Generates a compact, deterministic tool catalog description from registered tasks for Stage 6 AI prompts.
	 */
	public String buildAiToolSchemaSummary() {
		StringBuilder sb = new StringBuilder();
		for (CompanionTaskDefinition def : tasks.values()) {
			if (!sb.isEmpty()) {
				sb.append('\n');
			}
			sb.append(def.id()).append(" (").append(def.displayName()).append("): ").append(def.description());
			if (!def.parameters().isEmpty()) {
				sb.append(" | params: ");
				for (int i = 0; i < def.parameters().size(); i++) {
					if (i > 0) {
						sb.append(", ");
					}
					TaskParamSpec p = def.parameters().get(i);
					sb.append(p.name()).append(':').append(p.type().name().toLowerCase())
							.append("(default=").append(p.defaultValue()).append(')');
				}
			}
		}
		return sb.toString();
	}

	public int size() {
		return tasks.size();
	}
}
