package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record DismissCompanionC2SPayload(int protocolVersion) implements CustomPacketPayload {
	public static final Type<DismissCompanionC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("dismiss_companion"));

	public static final StreamCodec<RegistryFriendlyByteBuf, DismissCompanionC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, DismissCompanionC2SPayload::protocolVersion,
					DismissCompanionC2SPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
