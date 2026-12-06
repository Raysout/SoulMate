package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.core.component.ProfileComponent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OpenOnboardingS2CPayload(
		int protocolVersion,
		int companionEntityId,
		ProfileComponent currentProfile) implements CustomPacketPayload {

	public static final Type<OpenOnboardingS2CPayload> TYPE =
			new Type<>(SoulMateMod.id("open_onboarding"));

	public static final StreamCodec<RegistryFriendlyByteBuf, OpenOnboardingS2CPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, OpenOnboardingS2CPayload::protocolVersion,
					ByteBufCodecs.VAR_INT, OpenOnboardingS2CPayload::companionEntityId,
					ProfileComponent.STREAM_CODEC, OpenOnboardingS2CPayload::currentProfile,
					OpenOnboardingS2CPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
