package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S payload switching the active AI dialogue mode between {@code api}, {@code local} (LLM), and {@code offline}.
 */
public record SetAiModeC2SPayload(
		int protocolVersion,
		String aiMode) implements CustomPacketPayload {

	public static final Type<SetAiModeC2SPayload> TYPE = new Type<>(SoulMateMod.id("set_ai_mode"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SetAiModeC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public SetAiModeC2SPayload decode(RegistryFriendlyByteBuf buf) {
			return new SetAiModeC2SPayload(buf.readVarInt(), buf.readUtf(24));
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, SetAiModeC2SPayload value) {
			buf.writeVarInt(value.protocolVersion);
			buf.writeUtf(value.aiMode != null ? value.aiMode : "api", 24);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
