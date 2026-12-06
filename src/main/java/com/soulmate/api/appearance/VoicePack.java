package com.soulmate.api.appearance;

import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Named voice pack mapping {@link VoiceEvent} triggers to mono OGG sound identifiers.
 * Built-in packs, addon packs, resource packs, and user custom voice packs in {@code config/soulmate/voices/}
 * all share this contract.
 */
public record VoicePack(
		Identifier id,
		String displayName,
		Identifier defaultGenderId,
		Map<VoiceEvent, Identifier> soundEvents,
		boolean userCustomPack) {

	public VoicePack {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(displayName, "displayName");
		Objects.requireNonNull(defaultGenderId, "defaultGenderId");
		EnumMap<VoiceEvent, Identifier> copy = new EnumMap<>(VoiceEvent.class);
		if (soundEvents != null) {
			copy.putAll(soundEvents);
		}
		soundEvents = Map.copyOf(copy);
	}

	public Optional<Identifier> soundFor(VoiceEvent event) {
		Identifier exact = soundEvents.get(event);
		if (exact != null) {
			return Optional.of(exact);
		}
		return Optional.ofNullable(soundEvents.get(VoiceEvent.GREETING));
	}
}
