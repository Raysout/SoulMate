package com.soulmate.registry;

import com.soulmate.api.dialogue.DialogueProvider;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Central registry for pluggable {@link DialogueProvider}s (local LLM, OpenAI-compatible API, offline fallback, addons).
 */
public final class DialogueProviderRegistry {
	private final Map<Identifier, DialogueProvider> byId = new LinkedHashMap<>();

	public void register(DialogueProvider provider) {
		Objects.requireNonNull(provider, "provider");
		Objects.requireNonNull(provider.id(), "provider.id");
		if (byId.containsKey(provider.id())) {
			throw new IllegalArgumentException("Duplicate DialogueProvider: " + provider.id());
		}
		byId.put(provider.id(), provider);
	}

	public Optional<DialogueProvider> get(Identifier id) {
		return Optional.ofNullable(byId.get(id));
	}

	public List<DialogueProvider> allOrdered() {
		List<DialogueProvider> sorted = new ArrayList<>(byId.values());
		sorted.sort(Comparator.comparingInt(DialogueProvider::priority)
				.thenComparing(p -> p.id().toString()));
		return List.copyOf(sorted);
	}

	public int size() {
		return byId.size();
	}
}
