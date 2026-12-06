package com.soulmate.registry;

import com.soulmate.api.tactical.TacticalAdvisor;
import com.soulmate.api.tactical.TacticalContext;
import com.soulmate.api.tactical.TacticalPlan;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Priority-ordered registry of {@link TacticalAdvisor} rules powering SoulMate's core tactical mini-brain.
 */
public final class TacticalAdvisorRegistry {
	private final Map<Identifier, TacticalAdvisor> advisorsById = new LinkedHashMap<>();

	public void register(TacticalAdvisor advisor) {
		Objects.requireNonNull(advisor, "advisor");
		advisorsById.put(advisor.id(), advisor);
	}

	public List<TacticalAdvisor> orderedAdvisors() {
		List<TacticalAdvisor> list = new ArrayList<>(advisorsById.values());
		list.sort(Comparator.comparingInt(TacticalAdvisor::priority));
		return List.copyOf(list);
	}

	public Optional<TacticalPlan> advise(TacticalContext context) {
		List<TacticalAdvisor> ordered = orderedAdvisors();
		for (int i = 0; i < ordered.size(); i++) {
			Optional<TacticalPlan> plan = ordered.get(i).advise(context);
			if (plan.isPresent() && plan.get().action() != TacticalPlan.Action.NONE) {
				return plan;
			}
		}
		return Optional.empty();
	}

	public int size() {
		return advisorsById.size();
	}
}
