package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C packet delivering a triggered environment or player-action reaction to the client
 * for 3D overhead thought bubble rendering, actionbar, or chat delivery.
 */
public record CompanionReactionS2CPayload(
		int protocolVersion,
		int companionEntityId,
		Identifier ruleId,
		String domain,
		String thoughtKey,
		String deliveryMode) implements CustomPacketPayload {

	public static final Type<CompanionReactionS2CPayload> TYPE = new Type<>(SoulMateMod.id("companion_reaction"));

	public static final StreamCodec<RegistryFriendlyByteBuf, CompanionReactionS2CPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public CompanionReactionS2CPayload decode(RegistryFriendlyByteBuf buf) {
			return new CompanionReactionS2CPayload(
					buf.readVarInt(),
					buf.readVarInt(),
					Identifier.STREAM_CODEC.decode(buf),
					buf.readUtf(24),
					buf.readUtf(128),
					buf.readUtf(24));
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, CompanionReactionS2CPayload value) {
			buf.writeVarInt(value.protocolVersion);
			buf.writeVarInt(value.companionEntityId);
			Identifier.STREAM_CODEC.encode(buf, value.ruleId);
			buf.writeUtf(value.domain != null ? value.domain : "environment", 24);
			buf.writeUtf(value.thoughtKey != null ? value.thoughtKey : "", 128);
			buf.writeUtf(value.deliveryMode != null ? value.deliveryMode : "overhead", 24);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
