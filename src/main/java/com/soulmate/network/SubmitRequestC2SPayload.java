package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

public record SubmitRequestC2SPayload(
		int protocolVersion,
		Identifier requestId,
		Map<String, String> params) implements CustomPacketPayload {

	public static final Type<SubmitRequestC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("submit_request"));

	private static final StreamCodec<RegistryFriendlyByteBuf, Map<String, String>> PARAMS_CODEC =
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.stringUtf8(32), ByteBufCodecs.stringUtf8(96), 8);

	public static final StreamCodec<RegistryFriendlyByteBuf, SubmitRequestC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, SubmitRequestC2SPayload::protocolVersion,
					Identifier.STREAM_CODEC, SubmitRequestC2SPayload::requestId,
					PARAMS_CODEC, SubmitRequestC2SPayload::params,
					SubmitRequestC2SPayload::new
			);

	public SubmitRequestC2SPayload {
		params = params != null ? Map.copyOf(params) : Map.of();
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
