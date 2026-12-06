package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.core.component.ProfileComponent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ProfileSyncS2CPayload(
		int protocolVersion,
		int companionEntityId,
		ProfileComponent profile) implements CustomPacketPayload {

	public static final Type<ProfileSyncS2CPayload> TYPE =
			new Type<>(SoulMateMod.id("profile_sync"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ProfileSyncS2CPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, ProfileSyncS2CPayload::protocolVersion,
					ByteBufCodecs.VAR_INT, ProfileSyncS2CPayload::companionEntityId,
					ProfileComponent.STREAM_CODEC, ProfileSyncS2CPayload::profile,
					ProfileSyncS2CPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
