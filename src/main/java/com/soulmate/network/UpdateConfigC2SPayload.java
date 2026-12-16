package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record UpdateConfigC2SPayload(int protocolVersion, String configJson) implements CustomPacketPayload {
	public static final Type<UpdateConfigC2SPayload> TYPE = new Type<>(SoulMateMod.id("update_config"));
	public static final int MAX_JSON_LENGTH = 8192;

	public static final StreamCodec<RegistryFriendlyByteBuf, UpdateConfigC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public UpdateConfigC2SPayload decode(RegistryFriendlyByteBuf buf) {
			return new UpdateConfigC2SPayload(buf.readVarInt(), buf.readUtf(MAX_JSON_LENGTH));
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, UpdateConfigC2SPayload p) {
			buf.writeVarInt(p.protocolVersion);
			String safe = p.configJson != null ? p.configJson : "{}";
			if (safe.length() > MAX_JSON_LENGTH) {
				safe = safe.substring(0, MAX_JSON_LENGTH);
			}
			buf.writeUtf(safe, MAX_JSON_LENGTH);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
