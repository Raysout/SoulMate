package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.skin.SkinValidator;
import com.soulmate.core.state.WorldCompanionManager;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

public final class SoulMateNetworking {
	public static final int PROTOCOL_VERSION = 1;

	private SoulMateNetworking() {
	}

	public static void registerCommon() {
		// S2C payloads
		PayloadTypeRegistry.clientboundPlay().register(OpenOnboardingS2CPayload.TYPE, OpenOnboardingS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ProfileSyncS2CPayload.TYPE, ProfileSyncS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SkinDataS2CPayload.TYPE, SkinDataS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PlayCompanionVoiceS2CPayload.TYPE, PlayCompanionVoiceS2CPayload.STREAM_CODEC);

		// C2S payloads
		PayloadTypeRegistry.serverboundPlay().register(SaveProfileC2SPayload.TYPE, SaveProfileC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(UploadSkinC2SPayload.TYPE, UploadSkinC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(RequestSkinC2SPayload.TYPE, RequestSkinC2SPayload.STREAM_CODEC);

		ServerPlayNetworking.registerGlobalReceiver(SaveProfileC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				SoulMateMod.LOGGER.warn("Rejected SaveProfileC2S with protocol {}", payload.protocolVersion());
				return;
			}
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				WorldCompanionManager manager = WorldCompanionManager.get(context.server());
				manager.applyProfileUpdate(player, payload.profile());
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(UploadSkinC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				return;
			}
			ServerPlayer player = context.player();
			byte[] raw = payload.pngBytes();
			context.server().execute(() -> {
				try {
					SkinValidator.ValidatedSkin saved = ServerSkinStorage.saveValidated(context.server(), raw);
					SkinDataS2CPayload response = new SkinDataS2CPayload(
							PROTOCOL_VERSION, saved.sha256Hex(), saved.pngBytes());
					for (ServerPlayer online : context.server().getPlayerList().getPlayers()) {
						ServerPlayNetworking.send(online, response);
					}
					SoulMateMod.LOGGER.info("Saved uploaded companion skin {} ({} bytes) from {}",
							saved.sha256Hex(), saved.pngBytes().length, player.getName().getString());
				} catch (IllegalArgumentException e) {
					SoulMateMod.LOGGER.warn("Rejected invalid skin upload from {}: {}",
							player.getName().getString(), e.getMessage());
					player.sendSystemMessage(Component.literal("[SoulMate] Invalid skin: " + e.getMessage()));
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(RequestSkinC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				return;
			}
			ServerPlayer player = context.player();
			String sha = payload.sha256Hex();
			context.server().execute(() -> {
				Optional<byte[]> bytes = ServerSkinStorage.load(context.server(), sha);
				bytes.ifPresent(data -> ServerPlayNetworking.send(
						player, new SkinDataS2CPayload(PROTOCOL_VERSION, sha, data)));
			});
		});

		EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
			if (entity instanceof CompanionEntity companion) {
				sendProfileSync(player, companion);
			}
		});
	}

	public static void sendOpenOnboarding(ServerPlayer player, CompanionEntity companion) {
		if (ServerPlayNetworking.canSend(player, OpenOnboardingS2CPayload.TYPE)) {
			ServerPlayNetworking.send(player, new OpenOnboardingS2CPayload(
					PROTOCOL_VERSION, companion.getId(), companion.profile()));
		}
	}

	public static void sendProfileSync(ServerPlayer player, CompanionEntity companion) {
		if (ServerPlayNetworking.canSend(player, ProfileSyncS2CPayload.TYPE)) {
			ServerPlayNetworking.send(player, new ProfileSyncS2CPayload(
					PROTOCOL_VERSION, companion.getId(), companion.profile()));
		}
	}

	public static void broadcastProfileSync(CompanionEntity companion) {
		if (!(companion.level() instanceof ServerLevel level)) {
			return;
		}
		ProfileSyncS2CPayload payload = new ProfileSyncS2CPayload(
				PROTOCOL_VERSION, companion.getId(), companion.profile());
		for (ServerPlayer player : level.players()) {
			if (ServerPlayNetworking.canSend(player, ProfileSyncS2CPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}
}
