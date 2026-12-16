package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.emotion.CharacterAxes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SaveCharacterAxesC2SPayload(
		int protocolVersion,
		float kindness,
		float courage,
		float sociability,
		float diligence) implements CustomPacketPayload {

	public static final Type<SaveCharacterAxesC2SPayload> TYPE = new Type<>(SoulMateMod.id("save_character_axes"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SaveCharacterAxesC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public SaveCharacterAxesC2SPayload decode(RegistryFriendlyByteBuf buf) {
			return new SaveCharacterAxesC2SPayload(
					buf.readVarInt(),
					buf.readFloat(),
					buf.readFloat(),
					buf.readFloat(),
					buf.readFloat());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, SaveCharacterAxesC2SPayload p) {
			buf.writeVarInt(p.protocolVersion);
			buf.writeFloat(p.kindness);
			buf.writeFloat(p.courage);
			buf.writeFloat(p.sociability);
			buf.writeFloat(p.diligence);
		}
	};

	public CharacterAxes toAxes() {
		return new CharacterAxes(kindness, courage, sociability, diligence);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
