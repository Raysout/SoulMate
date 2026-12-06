package com.soulmate.core.audio;

import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.VoiceEvent;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.EnumMap;
import java.util.Map;

public final class SoulMateSounds {
	public static final Map<VoiceEvent, Identifier> MALE_VOICE_IDS = new EnumMap<>(VoiceEvent.class);
	public static final Map<VoiceEvent, Identifier> FEMALE_VOICE_IDS = new EnumMap<>(VoiceEvent.class);

	private static boolean registered = false;

	private SoulMateSounds() {
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;
		for (VoiceEvent event : VoiceEvent.values()) {
			MALE_VOICE_IDS.put(event, registerSound("voice.male." + event.key()));
			FEMALE_VOICE_IDS.put(event, registerSound("voice.female." + event.key()));
		}
	}

	private static Identifier registerSound(String path) {
		Identifier id = SoulMateMod.id(path);
		Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
		return id;
	}
}
