package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.core.skin.SkinValidator;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SkinDataS2CPayload(
		int protocolVersion,
		String sha256Hex,
		byte[] pngBytes) implements CustomPacketPayload {

	public static final Type<SkinDataS2CPayload> TYPE =
			new Type<>(SoulMateMod.id("skin_data"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SkinDataS2CPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, SkinDataS2CPayload::protocolVersion,
					ByteBufCodecs.stringUtf8(64), SkinDataS2CPayload::sha256Hex,
					ByteBufCodecs.byteArray(SkinValidator.MAX_NETWORK_BYTES), SkinDataS2CPayload::pngBytes,
					SkinDataS2CPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
