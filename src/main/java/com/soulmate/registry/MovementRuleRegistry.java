package com.soulmate.registry;

import com.soulmate.api.pathing.MovementRule;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Priority-ordered registry of 3D A* {@link MovementRule} implementations.
 * Maintains a pre-sorted array cache so hot-path A* node expansion performs zero allocations.
 */
public final class MovementRuleRegistry {
	private final Map<Identifier, MovementRule> rulesById = new LinkedHashMap<>();
	private volatile MovementRule[] cachedOrdered = new MovementRule[0];

	public synchronized void register(MovementRule rule) {
		Objects.requireNonNull(rule, "rule");
		rulesById.put(rule.id(), rule);
		List<MovementRule> sorted = new ArrayList<>(rulesById.values());
		sorted.sort(Comparator.comparingInt(MovementRule::priority));
		cachedOrdered = sorted.toArray(new MovementRule[0]);
	}

	public MovementRule[] orderedArray() {
		return cachedOrdered;
	}

	public List<MovementRule> orderedRules() {
		return List.of(cachedOrdered);
	}

	public int size() {
		return cachedOrdered.length;
	}
}
