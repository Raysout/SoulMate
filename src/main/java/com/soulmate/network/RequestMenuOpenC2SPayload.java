package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record RequestMenuOpenC2SPayload(int protocolVersion) implements CustomPacketPayload {
	public static final Type<RequestMenuOpenC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("request_menu_open"));

	public static final StreamCodec<RegistryFriendlyByteBuf, RequestMenuOpenC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, RequestMenuOpenC2SPayload::protocolVersion,
					RequestMenuOpenC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
