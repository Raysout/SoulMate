package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record UnlockSkillC2SPayload(int protocolVersion, Identifier skillId) implements CustomPacketPayload {
	public static final Type<UnlockSkillC2SPayload> TYPE = new Type<>(SoulMateMod.id("unlock_skill"));

	public static final StreamCodec<RegistryFriendlyByteBuf, UnlockSkillC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public UnlockSkillC2SPayload decode(RegistryFriendlyByteBuf buf) {
			int ver = buf.readVarInt();
			Identifier id = Identifier.STREAM_CODEC.decode(buf);
			return new UnlockSkillC2SPayload(ver, id);
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, UnlockSkillC2SPayload payload) {
			buf.writeVarInt(payload.protocolVersion);
			Identifier.STREAM_CODEC.encode(buf, payload.skillId);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
