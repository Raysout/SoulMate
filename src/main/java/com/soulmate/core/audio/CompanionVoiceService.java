package com.soulmate.core.audio;

import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.network.PlayCompanionVoiceS2CPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.Optional;

/**
 * Plays 3D-positioned mono companion voice events according to the companion's selected {@link VoicePack}
 * (supporting built-in packs, addon packs, resource packs, and user custom packs in {@code config/soulmate/voices/}).
 */
public final class CompanionVoiceService {
	private static final double VOICE_BROADCAST_RADIUS_SQ = 48.0 * 48.0;

	private CompanionVoiceService() {
	}

	public static void play(CompanionEntity companion, VoiceEvent event) {
		if (!(companion.level() instanceof ServerLevel level)) {
			return;
		}
		ProfileComponent profile = companion.profile();
		SoulMateRegistriesImpl registries = SoulMateRegistriesImpl.instance();
		GenderProfile gender = registries.genderProfiles().getOrDefault(profile.genderId());

		VoicePack defaultGenderPack = registries.voicePacks().get(gender.defaultVoicePackId()).orElse(null);
		Identifier fallbackSoundId = defaultGenderPack != null
				? defaultGenderPack.soundFor(event).orElse(SoulMateSounds.MALE_VOICE_IDS.get(event))
				: SoulMateSounds.MALE_VOICE_IDS.get(event);

		Optional<VoicePack> selectedOpt = registries.voicePacks().get(profile.voicePackId());
		boolean isUserCustom = selectedOpt.map(VoicePack::userCustomPack)
				.orElse(profile.voicePackId().getPath().startsWith(CustomVoicePackLoader.CUSTOM_PREFIX));

		if (isUserCustom) {
			PlayCompanionVoiceS2CPayload payload = new PlayCompanionVoiceS2CPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					companion.getId(),
					profile.voicePackId(),
					event,
					fallbackSoundId);
			for (ServerPlayer player : level.players()) {
				if (player.distanceToSqr(companion) <= VOICE_BROADCAST_RADIUS_SQ
						&& ServerPlayNetworking.canSend(player, PlayCompanionVoiceS2CPayload.TYPE)) {
					ServerPlayNetworking.send(player, payload);
				}
			}
			return;
		}

		Identifier soundId = selectedOpt
				.flatMap(pack -> pack.soundFor(event))
				.orElse(fallbackSoundId);

		SoundEvent soundEvent = BuiltInRegistries.SOUND_EVENT.getValue(soundId);
		if (soundEvent != null) {
			level.playSound(null, companion, soundEvent, SoundSource.NEUTRAL, 1.0f, 1.0f);
		}
	}
}
