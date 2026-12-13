package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record CompanionUiSyncS2CPayload(
		int protocolVersion,
		boolean openScreen,
		CompanionUiSnapshot snapshot) implements CustomPacketPayload {

	public static final Type<CompanionUiSyncS2CPayload> TYPE =
			new Type<>(SoulMateMod.id("ui_sync"));

	public static final StreamCodec<RegistryFriendlyByteBuf, CompanionUiSyncS2CPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, CompanionUiSyncS2CPayload::protocolVersion,
					ByteBufCodecs.BOOL, CompanionUiSyncS2CPayload::openScreen,
					CompanionUiSnapshot.STREAM_CODEC, CompanionUiSyncS2CPayload::snapshot,
					CompanionUiSyncS2CPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
