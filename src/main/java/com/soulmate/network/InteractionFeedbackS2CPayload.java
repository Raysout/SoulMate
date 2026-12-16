package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C payload displaying a floating emotion-feedback chip on the HUD when a tactile or cutscene interaction completes.
 */
public record InteractionFeedbackS2CPayload(
		int protocolVersion,
		Identifier interactionId,
		String feedbackKey,
		int accentRgb) implements CustomPacketPayload {

	public static final Type<InteractionFeedbackS2CPayload> TYPE = new Type<>(SoulMateMod.id("interaction_feedback"));

	public static final StreamCodec<RegistryFriendlyByteBuf, InteractionFeedbackS2CPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public InteractionFeedbackS2CPayload decode(RegistryFriendlyByteBuf buf) {
			return new InteractionFeedbackS2CPayload(
					buf.readVarInt(),
					Identifier.STREAM_CODEC.decode(buf),
					buf.readUtf(96),
					buf.readInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, InteractionFeedbackS2CPayload value) {
			buf.writeVarInt(value.protocolVersion);
			Identifier.STREAM_CODEC.encode(buf, value.interactionId);
			buf.writeUtf(value.feedbackKey != null ? value.feedbackKey : "", 96);
			buf.writeInt(value.accentRgb);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
