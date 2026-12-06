package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.core.component.ProfileComponent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SaveProfileC2SPayload(
		int protocolVersion,
		ProfileComponent profile) implements CustomPacketPayload {

	public static final Type<SaveProfileC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("save_profile"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SaveProfileC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, SaveProfileC2SPayload::protocolVersion,
					ProfileComponent.STREAM_CODEC, SaveProfileC2SPayload::profile,
					SaveProfileC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
