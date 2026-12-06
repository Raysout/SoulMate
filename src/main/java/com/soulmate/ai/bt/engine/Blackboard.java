package com.soulmate.ai.bt.engine;

import com.soulmate.api.bt.BtBlackboard;
import com.soulmate.api.bt.MemoryKey;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class Blackboard implements BtBlackboard {
	private static final long NO_EXPIRY = Long.MIN_VALUE;

	private record Entry(Object value, long expiresAtGameTime) {
		boolean isExpired(long currentGameTime) {
			return expiresAtGameTime != NO_EXPIRY && currentGameTime >= expiresAtGameTime;
		}
	}

	private final Map<MemoryKey<?>, Entry> entries = new HashMap<>();

	@Override
	public <T> Optional<T> get(MemoryKey<T> key, long currentGameTime) {
		Objects.requireNonNull(key, "key");
		Entry entry = entries.get(key);
		if (entry == null) {
			return Optional.empty();
		}
		if (entry.isExpired(currentGameTime)) {
			entries.remove(key);
			return Optional.empty();
		}
		return Optional.of(key.valueType().cast(entry.value()));
	}

	@Override
	public <T> void set(MemoryKey<T> key, T value) {
		setInternal(key, value, NO_EXPIRY);
	}

	@Override
	public <T> void set(MemoryKey<T> key, T value, long expiresAtGameTime) {
		setInternal(key, value, expiresAtGameTime);
	}

	private <T> void setInternal(MemoryKey<T> key, T value, long expiresAtGameTime) {
		Objects.requireNonNull(key, "key");
		Objects.requireNonNull(value, "value");
		if (!key.valueType().isInstance(value)) {
			throw new IllegalArgumentException(
					"Value for key " + key.id() + " must be " + key.valueType().getName()
							+ " but got " + value.getClass().getName());
		}
		entries.put(key, new Entry(value, expiresAtGameTime));
	}

	@Override
	public void remove(MemoryKey<?> key) {
		entries.remove(Objects.requireNonNull(key, "key"));
	}

	@Override
	public boolean has(MemoryKey<?> key, long currentGameTime) {
		return get(key, currentGameTime).isPresent();
	}

	@Override
	public Map<Identifier, String> snapshot(long currentGameTime) {
		Map<Identifier, String> result = new LinkedHashMap<>();
		var iterator = entries.entrySet().iterator();
		while (iterator.hasNext()) {
			var mapEntry = iterator.next();
			Entry entry = mapEntry.getValue();
			if (entry.isExpired(currentGameTime)) {
				iterator.remove();
			} else {
				result.put(mapEntry.getKey().id(), String.valueOf(entry.value()));
			}
		}
		return result;
	}
}
