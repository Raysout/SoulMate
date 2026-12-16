package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.core.dialogue.DialogueService;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SendChatMessageC2SPayload(int protocolVersion, String message) implements CustomPacketPayload {
	public static final Type<SendChatMessageC2SPayload> TYPE = new Type<>(SoulMateMod.id("send_chat_message"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SendChatMessageC2SPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public SendChatMessageC2SPayload decode(RegistryFriendlyByteBuf buf) {
			int ver = buf.readVarInt();
			String msg = buf.readUtf(DialogueService.MAX_PLAYER_MESSAGE_LENGTH);
			return new SendChatMessageC2SPayload(ver, msg);
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, SendChatMessageC2SPayload payload) {
			buf.writeVarInt(payload.protocolVersion);
			String safe = payload.message != null ? payload.message : "";
			if (safe.length() > DialogueService.MAX_PLAYER_MESSAGE_LENGTH) {
				safe = safe.substring(0, DialogueService.MAX_PLAYER_MESSAGE_LENGTH);
			}
			buf.writeUtf(safe, DialogueService.MAX_PLAYER_MESSAGE_LENGTH);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
