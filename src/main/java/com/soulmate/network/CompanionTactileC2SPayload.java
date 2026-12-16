package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S payload sent by {@code TactileInteractionClientController} during empty-hand LMB-hold tactile interactions.
 */
public record CompanionTactileC2SPayload(
		int protocolVersion,
		int companionEntityId,
		Identifier interactionId,
		float progress) implements CustomPacketPayload {

	public static final Type<CompanionTactileC2SPayload> TYPE = new Type<>(SoulMateMod.id("tactile_interaction"));

	public static final StreamCodec<RegistryFriendlyByteBuf, CompanionTactileC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public CompanionTactileC2SPayload decode(RegistryFriendlyByteBuf buf) {
			return new CompanionTactileC2SPayload(
					buf.readVarInt(),
					buf.readVarInt(),
					Identifier.STREAM_CODEC.decode(buf),
					buf.readFloat());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, CompanionTactileC2SPayload value) {
			buf.writeVarInt(value.protocolVersion);
			buf.writeVarInt(value.companionEntityId);
			Identifier.STREAM_CODEC.encode(buf, value.interactionId);
			buf.writeFloat(value.progress);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
