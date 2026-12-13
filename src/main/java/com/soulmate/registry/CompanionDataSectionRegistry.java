package com.soulmate.registry;

import com.soulmate.api.ui.CompanionUiDataProvider;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class CompanionDataSectionRegistry {
	private final Map<Identifier, CompanionUiDataProvider> byId = new LinkedHashMap<>();

	public void register(CompanionUiDataProvider provider) {
		Objects.requireNonNull(provider, "provider");
		if (byId.containsKey(provider.id())) {
			throw new IllegalArgumentException("Duplicate CompanionUiDataProvider id: " + provider.id());
		}
		byId.put(provider.id(), provider);
	}

	public Optional<CompanionUiDataProvider> get(Identifier id) {
		return Optional.ofNullable(byId.get(id));
	}

	public List<CompanionUiDataProvider> all() {
		return List.copyOf(byId.values());
	}

	public int size() {
		return byId.size();
	}
}
