package com.soulmate.api.bt;

import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Optional;

public interface BtBlackboard {
	<T> Optional<T> get(MemoryKey<T> key, long currentGameTime);

	<T> void set(MemoryKey<T> key, T value);

	<T> void set(MemoryKey<T> key, T value, long expiresAtGameTime);

	void remove(MemoryKey<?> key);

	boolean has(MemoryKey<?> key, long currentGameTime);

	Map<Identifier, String> snapshot(long currentGameTime);
}
