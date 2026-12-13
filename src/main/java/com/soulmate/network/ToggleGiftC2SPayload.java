package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ToggleGiftC2SPayload(int protocolVersion, int slotIndex) implements CustomPacketPayload {
	public static final Type<ToggleGiftC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("toggle_gift"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ToggleGiftC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, ToggleGiftC2SPayload::protocolVersion,
					ByteBufCodecs.VAR_INT, ToggleGiftC2SPayload::slotIndex,
					ToggleGiftC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
