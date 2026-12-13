package com.soulmate.registry;

import com.soulmate.api.mind.MemoryConsolidator;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class MemoryConsolidatorRegistry {
	private final Map<Identifier, MemoryConsolidator> byId = new LinkedHashMap<>();
	private volatile List<MemoryConsolidator> sortedCache = List.of();

	public void register(MemoryConsolidator consolidator) {
		Objects.requireNonNull(consolidator, "consolidator");
		Identifier id = Objects.requireNonNull(consolidator.id(), "consolidator.id()");
		if (byId.containsKey(id)) {
			throw new IllegalArgumentException("Duplicate MemoryConsolidator id: " + id);
		}
		byId.put(id, consolidator);
		List<MemoryConsolidator> sorted = new ArrayList<>(byId.values());
		sorted.sort(Comparator.comparingInt(MemoryConsolidator::priority));
		sortedCache = List.copyOf(sorted);
	}

	public List<MemoryConsolidator> all() {
		return sortedCache;
	}

	public int size() {
		return byId.size();
	}
}
