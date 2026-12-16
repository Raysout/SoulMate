package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C packet sent when the companion experiences a visible learning moment (e.g. Lv. 0 -> Lv. 1 via observation),
 * triggering the gold HUD toast banner on the owner's client.
 */
public record LearningMomentS2CPayload(
		int protocolVersion,
		Identifier branchId,
		int newLevel,
		boolean viaObservation,
		String companionName) implements CustomPacketPayload {

	public static final Type<LearningMomentS2CPayload> TYPE = new Type<>(SoulMateMod.id("learning_moment"));

	public static final StreamCodec<RegistryFriendlyByteBuf, LearningMomentS2CPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public LearningMomentS2CPayload decode(RegistryFriendlyByteBuf buf) {
			int proto = buf.readVarInt();
			Identifier branchId = Identifier.STREAM_CODEC.decode(buf);
			int level = buf.readVarInt();
			boolean viaObs = buf.readBoolean();
			String name = buf.readUtf(64);
			return new LearningMomentS2CPayload(proto, branchId, level, viaObs, name);
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, LearningMomentS2CPayload value) {
			buf.writeVarInt(value.protocolVersion);
			Identifier.STREAM_CODEC.encode(buf, value.branchId);
			buf.writeVarInt(value.newLevel);
			buf.writeBoolean(value.viaObservation);
			buf.writeUtf(value.companionName != null ? value.companionName : "", 64);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
