package com.soulmate.network;

import com.soulmate.SoulMateMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record WaypointGotoC2SPayload(int protocolVersion, String waypointName) implements CustomPacketPayload {
	public static final Type<WaypointGotoC2SPayload> TYPE =
			new Type<>(SoulMateMod.id("waypoint_goto"));

	public static final StreamCodec<RegistryFriendlyByteBuf, WaypointGotoC2SPayload> STREAM_CODEC =
			StreamCodec.composite(
					ByteBufCodecs.VAR_INT, WaypointGotoC2SPayload::protocolVersion,
					ByteBufCodecs.stringUtf8(48), WaypointGotoC2SPayload::waypointName,
					WaypointGotoC2SPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
