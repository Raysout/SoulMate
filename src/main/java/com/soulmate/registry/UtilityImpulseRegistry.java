package com.soulmate.registry;

import com.soulmate.api.mind.UtilityImpulse;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Registry of pluggable {@link UtilityImpulse} behaviors evaluated by {@code UtilityDirector}.
 */
public final class UtilityImpulseRegistry {
	private final Map<Identifier, UtilityImpulse> byId = new LinkedHashMap<>();

	public synchronized void register(UtilityImpulse impulse) {
		Objects.requireNonNull(impulse, "impulse");
		Identifier id = Objects.requireNonNull(impulse.id(), "impulse.id");
		if (byId.containsKey(id)) {
			throw new IllegalArgumentException("Duplicate utility impulse id: " + id);
		}
		byId.put(id, impulse);
	}

	public synchronized List<UtilityImpulse> all() {
		return Collections.unmodifiableList(new ArrayList<>(byId.values()));
	}
}
