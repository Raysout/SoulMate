package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

public record IssueTaskC2SPayload(
		int protocolVersion,
		Identifier taskId,
		Map<String, String> params) implements CustomPacketPayload {

	public static final Type<IssueTaskC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("issue_task"));

	private static final StreamCodec<RegistryFriendlyByteBuf, Map<String, String>> PARAMS_CODEC =
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.stringUtf8(32), ByteBufCodecs.stringUtf8(96), 8);

	public static final StreamCodec<RegistryFriendlyByteBuf, IssueTaskC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, IssueTaskC2SPayload::protocolVersion,
					Identifier.STREAM_CODEC, IssueTaskC2SPayload::taskId,
					PARAMS_CODEC, IssueTaskC2SPayload::params,
					IssueTaskC2SPayload::new
			);

	public IssueTaskC2SPayload {
		params = params != null ? Map.copyOf(params) : Map.of();
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
