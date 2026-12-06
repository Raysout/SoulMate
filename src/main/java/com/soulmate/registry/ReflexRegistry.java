package com.soulmate.registry;

import com.soulmate.api.tactical.CompanionReflex;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Priority-ordered registry of proactive {@link CompanionReflex} instincts.
 */
public final class ReflexRegistry {
	private final Map<Identifier, CompanionReflex> reflexesById = new LinkedHashMap<>();
	private volatile List<CompanionReflex> cachedOrdered = List.of();

	public synchronized void register(CompanionReflex reflex) {
		Objects.requireNonNull(reflex, "reflex");
		reflexesById.put(reflex.id(), reflex);
		List<CompanionReflex> sorted = new ArrayList<>(reflexesById.values());
		sorted.sort(Comparator.comparingInt(CompanionReflex::priority));
		cachedOrdered = List.copyOf(sorted);
	}

	public List<CompanionReflex> orderedReflexes() {
		return cachedOrdered;
	}

	public int size() {
		return cachedOrdered.size();
	}
}
