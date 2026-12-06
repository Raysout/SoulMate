package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record CancelTaskC2SPayload(int protocolVersion) implements CustomPacketPayload {
	public static final Type<CancelTaskC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("cancel_task"));

	public static final StreamCodec<RegistryFriendlyByteBuf, CancelTaskC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, CancelTaskC2SPayload::protocolVersion,
					CancelTaskC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
