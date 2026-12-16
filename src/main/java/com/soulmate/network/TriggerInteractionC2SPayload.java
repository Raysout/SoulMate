package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S payload triggering one of the 8 animated mini-cutscene interactions from UI or Radial Wheel.
 */
public record TriggerInteractionC2SPayload(
		int protocolVersion,
		Identifier interactionId) implements CustomPacketPayload {

	public static final Type<TriggerInteractionC2SPayload> TYPE = new Type<>(SoulMateMod.id("trigger_interaction"));

	public static final StreamCodec<RegistryFriendlyByteBuf, TriggerInteractionC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public TriggerInteractionC2SPayload decode(RegistryFriendlyByteBuf buf) {
			return new TriggerInteractionC2SPayload(buf.readVarInt(), Identifier.STREAM_CODEC.decode(buf));
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, TriggerInteractionC2SPayload value) {
			buf.writeVarInt(value.protocolVersion);
			Identifier.STREAM_CODEC.encode(buf, value.interactionId);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
