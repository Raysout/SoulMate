package com.soulmate.registry;

import com.soulmate.api.mind.MemoryModuleType;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Thread-safe registry of pluggable {@link MemoryModuleType} definitions (both SoulMate built-ins and third-party addons).
 */
public final class MemoryModuleRegistry {
	private final Map<Identifier, MemoryModuleType<?>> entries = Collections.synchronizedMap(new LinkedHashMap<>());

	public void register(MemoryModuleType<?> moduleType) {
		Objects.requireNonNull(moduleType, "moduleType");
		Objects.requireNonNull(moduleType.id(), "moduleType.id");
		entries.put(moduleType.id(), moduleType);
	}

	public Optional<MemoryModuleType<?>> get(Identifier id) {
		return Optional.ofNullable(entries.get(id));
	}

	public List<MemoryModuleType<?>> all() {
		synchronized (entries) {
			return new ArrayList<>(entries.values());
		}
	}

	public List<MemoryModuleType<?>> eagerTypes() {
		List<MemoryModuleType<?>> result = new ArrayList<>();
		synchronized (entries) {
			for (MemoryModuleType<?> type : entries.values()) {
				if (type.eagerLoad()) {
					result.add(type);
				}
			}
		}
		return result;
	}
}
