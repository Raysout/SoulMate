package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.core.skin.SkinValidator;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record UploadSkinC2SPayload(
		int protocolVersion,
		byte[] pngBytes) implements CustomPacketPayload {

	public static final Type<UploadSkinC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("upload_skin"));

	public static final StreamCodec<RegistryFriendlyByteBuf, UploadSkinC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, UploadSkinC2SPayload::protocolVersion,
					ByteBufCodecs.byteArray(SkinValidator.MAX_NETWORK_BYTES), UploadSkinC2SPayload::pngBytes,
					UploadSkinC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
