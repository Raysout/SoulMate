package com.soulmate.registry;

import com.soulmate.api.mind.ReactionRule;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Registry of lightweight non-interrupting {@link ReactionRule}s dispatched by {@code BrainEventBus}.
 */
public final class ReactionRuleRegistry {
	private final Map<Identifier, ReactionRule> byId = new LinkedHashMap<>();

	public synchronized void register(ReactionRule rule) {
		Objects.requireNonNull(rule, "rule");
		Identifier id = Objects.requireNonNull(rule.id(), "rule.id");
		if (byId.containsKey(id)) {
			throw new IllegalArgumentException("Duplicate reaction rule id: " + id);
		}
		byId.put(id, rule);
	}

	public synchronized List<ReactionRule> all() {
		return Collections.unmodifiableList(new ArrayList<>(byId.values()));
	}
}
