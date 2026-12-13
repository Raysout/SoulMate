package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.VoiceEvent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PlayCompanionVoiceS2CPayload(
		int protocolVersion,
		int companionEntityId,
		Identifier voicePackId,
		VoiceEvent voiceEvent,
		Identifier fallbackSoundId) implements CustomPacketPayload {

	public static final Type<PlayCompanionVoiceS2CPayload> TYPE =
			new Type<>(SoulMateMod.id("play_voice"));

	public static final StreamCodec<RegistryFriendlyByteBuf, PlayCompanionVoiceS2CPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, PlayCompanionVoiceS2CPayload::protocolVersion,
					ByteBufCodecs.VAR_INT, PlayCompanionVoiceS2CPayload::companionEntityId,
					Identifier.STREAM_CODEC, PlayCompanionVoiceS2CPayload::voicePackId,
					ByteBufCodecs.stringUtf8(32).map(VoiceEvent::fromKey, VoiceEvent::key), PlayCompanionVoiceS2CPayload::voiceEvent,
					Identifier.STREAM_CODEC, PlayCompanionVoiceS2CPayload::fallbackSoundId,
					PlayCompanionVoiceS2CPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
