package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.core.component.ProfileComponent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OpenCompanionMenuS2CPayload(
		int protocolVersion,
		int companionEntityId,
		ProfileComponent profile,
		String activeTaskSummary,
		int inventoryItemCount,
		String stanceName,
		int foodLevel) implements CustomPacketPayload {

	public static final Type<OpenCompanionMenuS2CPayload> TYPE =
			new Type<>(SoulMateMod.id("open_menu"));

	public static final StreamCodec<RegistryFriendlyByteBuf, OpenCompanionMenuS2CPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, OpenCompanionMenuS2CPayload::protocolVersion,
					ByteBufCodecs.VAR_INT, OpenCompanionMenuS2CPayload::companionEntityId,
					ProfileComponent.STREAM_CODEC, OpenCompanionMenuS2CPayload::profile,
					ByteBufCodecs.stringUtf8(128), OpenCompanionMenuS2CPayload::activeTaskSummary,
					ByteBufCodecs.VAR_INT, OpenCompanionMenuS2CPayload::inventoryItemCount,
					ByteBufCodecs.stringUtf8(32), OpenCompanionMenuS2CPayload::stanceName,
					ByteBufCodecs.VAR_INT, OpenCompanionMenuS2CPayload::foodLevel,
					OpenCompanionMenuS2CPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
