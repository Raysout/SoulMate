package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C packet triggering a synchronized 4-layer {@code AnimationClip} on all tracking clients
 * (used for reactions, tactile responses, mini-cutscenes, and {@code /companion anim play}).
 */
public record PlayCompanionClipS2CPayload(
		int protocolVersion,
		int companionEntityId,
		Identifier clipId,
		float durationSeconds,
		float weight) implements CustomPacketPayload {

	public static final Type<PlayCompanionClipS2CPayload> TYPE = new Type<>(SoulMateMod.id("play_companion_clip"));

	public static final StreamCodec<RegistryFriendlyByteBuf, PlayCompanionClipS2CPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public PlayCompanionClipS2CPayload decode(RegistryFriendlyByteBuf buf) {
			return new PlayCompanionClipS2CPayload(
					buf.readVarInt(),
					buf.readVarInt(),
					Identifier.STREAM_CODEC.decode(buf),
					buf.readFloat(),
					buf.readFloat());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, PlayCompanionClipS2CPayload value) {
			buf.writeVarInt(value.protocolVersion);
			buf.writeVarInt(value.companionEntityId);
			Identifier.STREAM_CODEC.encode(buf, value.clipId);
			buf.writeFloat(value.durationSeconds);
			buf.writeFloat(value.weight);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
