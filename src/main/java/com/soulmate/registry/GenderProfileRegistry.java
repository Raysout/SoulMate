package com.soulmate.registry;

import com.soulmate.api.appearance.GenderProfile;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class GenderProfileRegistry {
	private final Map<Identifier, GenderProfile> profiles = new LinkedHashMap<>();

	public void register(GenderProfile profile) {
		Objects.requireNonNull(profile, "profile");
		if (profiles.containsKey(profile.id())) {
			throw new IllegalArgumentException("Duplicate GenderProfile id: " + profile.id());
		}
		profiles.put(profile.id(), profile);
	}

	public Optional<GenderProfile> get(Identifier id) {
		return Optional.ofNullable(profiles.get(id));
	}

	public GenderProfile getOrDefault(Identifier id) {
		GenderProfile found = profiles.get(id);
		if (found != null) {
			return found;
		}
		return profiles.values().iterator().next();
	}

	public List<GenderProfile> all() {
		return List.copyOf(profiles.values());
	}

	public int size() {
		return profiles.size();
	}
}
