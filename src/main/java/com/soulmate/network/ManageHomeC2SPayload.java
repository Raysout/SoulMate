package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S packet from the Journal "Home &amp; Cozy" sub-tab: {@code goto_home} or {@code reset_home}.
 */
public record ManageHomeC2SPayload(
		int protocolVersion,
		String action) implements CustomPacketPayload {

	public static final String ACTION_GOTO_HOME = "goto_home";
	public static final String ACTION_RESET_HOME = "reset_home";

	public static final Type<ManageHomeC2SPayload> TYPE = new Type<>(SoulMateMod.id("manage_home"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ManageHomeC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public ManageHomeC2SPayload decode(RegistryFriendlyByteBuf buf) {
			return new ManageHomeC2SPayload(buf.readVarInt(), buf.readUtf(32));
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, ManageHomeC2SPayload value) {
			buf.writeVarInt(value.protocolVersion);
			buf.writeUtf(value.action != null ? value.action : "", 32);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
