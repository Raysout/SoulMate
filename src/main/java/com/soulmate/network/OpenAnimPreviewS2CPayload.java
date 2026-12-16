package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C packet sent by {@code /companion anim preview} to open {@code CompanionAnimPreviewScreen}.
 */
public record OpenAnimPreviewS2CPayload(int protocolVersion) implements CustomPacketPayload {
	public static final Type<OpenAnimPreviewS2CPayload> TYPE = new Type<>(SoulMateMod.id("open_anim_preview"));

	public static final StreamCodec<RegistryFriendlyByteBuf, OpenAnimPreviewS2CPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public OpenAnimPreviewS2CPayload decode(RegistryFriendlyByteBuf buf) {
			return new OpenAnimPreviewS2CPayload(buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, OpenAnimPreviewS2CPayload value) {
			buf.writeVarInt(value.protocolVersion);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
