package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OpenInventoryC2SPayload(int protocolVersion) implements CustomPacketPayload {
	public static final Type<OpenInventoryC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("open_inventory"));

	public static final StreamCodec<RegistryFriendlyByteBuf, OpenInventoryC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, OpenInventoryC2SPayload::protocolVersion,
					OpenInventoryC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
