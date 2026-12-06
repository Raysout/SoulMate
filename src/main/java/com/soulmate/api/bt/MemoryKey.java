package com.soulmate.api.bt;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Type-safe, namespaced key for reading and writing values in a companion's {@link BtBlackboard}.
 */
public record MemoryKey<T>(Identifier id, Class<T> valueType) {
	public MemoryKey {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(valueType, "valueType");
	}

	public static <T> MemoryKey<T> of(Identifier id, Class<T> valueType) {
		return new MemoryKey<>(id, valueType);
	}
}
