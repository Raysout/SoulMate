package com.soulmate.registry;

import com.soulmate.api.appearance.VoicePack;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class VoicePackRegistry {
	private final Map<Identifier, VoicePack> packs = new LinkedHashMap<>();

	public synchronized void register(VoicePack pack) {
		Objects.requireNonNull(pack, "pack");
		if (packs.containsKey(pack.id())) {
			throw new IllegalArgumentException("Duplicate VoicePack id: " + pack.id());
		}
		packs.put(pack.id(), pack);
	}

	public synchronized void registerOrReplace(VoicePack pack) {
		Objects.requireNonNull(pack, "pack");
		packs.put(pack.id(), pack);
	}

	public synchronized void clearUserCustomPacks() {
		packs.entrySet().removeIf(entry -> entry.getValue().userCustomPack());
	}

	public synchronized Optional<VoicePack> get(Identifier id) {
		return Optional.ofNullable(packs.get(id));
	}

	public synchronized List<VoicePack> all() {
		return List.copyOf(packs.values());
	}

	public synchronized int size() {
		return packs.size();
	}
}
