package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SkinRequestStatusS2CPayload(int protocolVersion, String sha256Hex, String status)
		implements CustomPacketPayload {
	public static final String STATUS_NOT_FOUND = "NOT_FOUND";
	public static final String STATUS_RATE_LIMITED = "RATE_LIMITED";
	public static final String STATUS_UPLOAD_REJECTED = "UPLOAD_REJECTED";

	public static final Type<SkinRequestStatusS2CPayload> TYPE =
			new Type<>(SoulMateMod.id("skin_request_status"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SkinRequestStatusS2CPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, SkinRequestStatusS2CPayload::protocolVersion,
					ByteBufCodecs.stringUtf8(64), SkinRequestStatusS2CPayload::sha256Hex,
					ByteBufCodecs.stringUtf8(32), SkinRequestStatusS2CPayload::status,
					SkinRequestStatusS2CPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
