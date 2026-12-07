package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SetStanceC2SPayload(int protocolVersion, String stanceName) implements CustomPacketPayload {
	public static final Type<SetStanceC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("set_stance"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SetStanceC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, SetStanceC2SPayload::protocolVersion,
					ByteBufCodecs.stringUtf8(32), SetStanceC2SPayload::stanceName,
					SetStanceC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
