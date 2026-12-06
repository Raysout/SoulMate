package com.soulmate.registry;

import com.soulmate.api.appearance.SkinSource;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class SkinSourceRegistry {
	private final Map<Identifier, SkinSource> sources = new LinkedHashMap<>();

	public void register(SkinSource source) {
		Objects.requireNonNull(source, "source");
		if (sources.containsKey(source.id())) {
			throw new IllegalArgumentException("Duplicate SkinSource id: " + source.id());
		}
		sources.put(source.id(), source);
	}

	public Optional<SkinSource> get(Identifier id) {
		return Optional.ofNullable(sources.get(id));
	}

	public List<SkinSource> all() {
		return List.copyOf(sources.values());
	}

	public int size() {
		return sources.size();
	}
}
