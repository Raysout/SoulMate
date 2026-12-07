package com.soulmate.registry;

import com.soulmate.api.mind.CompanionMechanic;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Registry of pluggable {@link CompanionMechanic} modules (hunger, auto-armor, addon vitals).
 */
public final class CompanionMechanicRegistry {
	private final Map<Identifier, CompanionMechanic> entries = new LinkedHashMap<>();

	public void register(CompanionMechanic mechanic) {
		Objects.requireNonNull(mechanic, "mechanic");
		Objects.requireNonNull(mechanic.id(), "mechanic.id");
		entries.put(mechanic.id(), mechanic);
	}

	public Optional<CompanionMechanic> get(Identifier id) {
		return Optional.ofNullable(entries.get(id));
	}

	public List<CompanionMechanic> all() {
		return new ArrayList<>(entries.values());
	}
}
