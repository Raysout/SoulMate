package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record RequestSkinC2SPayload(
		int protocolVersion,
		String sha256Hex) implements CustomPacketPayload {

	public static final Type<RequestSkinC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("request_skin"));

	public static final StreamCodec<RegistryFriendlyByteBuf, RequestSkinC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, RequestSkinC2SPayload::protocolVersion,
					ByteBufCodecs.stringUtf8(64), RequestSkinC2SPayload::sha256Hex,
					RequestSkinC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
