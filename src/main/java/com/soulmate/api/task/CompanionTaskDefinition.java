package com.soulmate.api.task;

import com.soulmate.api.bt.BtNode;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Single Source of Truth for a companion order/action.
 * Drives Behavior Tree subtree creation, dynamic UI controls, skill requirements, and AI Tool Schema generation.
 */
public record CompanionTaskDefinition(
		Identifier id,
		String displayName,
		String description,
		List<TaskParamSpec> parameters,
		Set<Identifier> requiredSkills,
		Function<TaskInstance, BtNode> subtreeFactory) {

	public CompanionTaskDefinition {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(displayName, "displayName");
		description = description != null ? description : "";
		parameters = parameters != null ? List.copyOf(parameters) : List.of();
		requiredSkills = requiredSkills != null ? Set.copyOf(requiredSkills) : Set.of();
		Objects.requireNonNull(subtreeFactory, "subtreeFactory");
	}

	public Map<String, String> normalizeParams(Map<String, String> rawParams) {
		Map<String, String> normalized = new LinkedHashMap<>();
		for (int i = 0; i < parameters.size(); i++) {
			TaskParamSpec spec = parameters.get(i);
			String raw = rawParams != null ? rawParams.get(spec.name()) : null;
			normalized.put(spec.name(), spec.normalize(raw));
		}
		return Map.copyOf(normalized);
	}

	public BtNode buildSubtree(TaskInstance instance) {
		return subtreeFactory.apply(instance);
	}
}
