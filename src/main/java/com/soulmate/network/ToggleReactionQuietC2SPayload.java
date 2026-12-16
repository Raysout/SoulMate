package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S packet toggling reaction Quiet Mode from the Journal "Reactions" sub-tab.
 */
public record ToggleReactionQuietC2SPayload(
		int protocolVersion,
		boolean quietMode) implements CustomPacketPayload {

	public static final Type<ToggleReactionQuietC2SPayload> TYPE = new Type<>(SoulMateMod.id("toggle_reaction_quiet"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ToggleReactionQuietC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public ToggleReactionQuietC2SPayload decode(RegistryFriendlyByteBuf buf) {
			return new ToggleReactionQuietC2SPayload(buf.readVarInt(), buf.readBoolean());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, ToggleReactionQuietC2SPayload value) {
			buf.writeVarInt(value.protocolVersion);
			buf.writeBoolean(value.quietMode);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
