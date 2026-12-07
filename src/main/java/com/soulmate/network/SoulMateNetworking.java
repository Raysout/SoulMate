package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.CompanionStance;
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
		PayloadTypeRegistry.clientboundPlay().register(OpenCompanionMenuS2CPayload.TYPE, OpenCompanionMenuS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ProfileSyncS2CPayload.TYPE, ProfileSyncS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SkinDataS2CPayload.TYPE, SkinDataS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PlayCompanionVoiceS2CPayload.TYPE, PlayCompanionVoiceS2CPayload.STREAM_CODEC);

		// C2S payloads
		PayloadTypeRegistry.serverboundPlay().register(SaveProfileC2SPayload.TYPE, SaveProfileC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(UploadSkinC2SPayload.TYPE, UploadSkinC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(RequestSkinC2SPayload.TYPE, RequestSkinC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(IssueTaskC2SPayload.TYPE, IssueTaskC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CancelTaskC2SPayload.TYPE, CancelTaskC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SubmitRequestC2SPayload.TYPE, SubmitRequestC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(OpenInventoryC2SPayload.TYPE, OpenInventoryC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetStanceC2SPayload.TYPE, SetStanceC2SPayload.STREAM_CODEC);

		ServerPlayNetworking.registerGlobalReceiver(SaveProfileC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				return;
			}
			ServerPlayer player = context.player();
			context.server().execute(() ->
					WorldCompanionManager.get(context.server()).applyProfileUpdate(player, payload.profile()));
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

		ServerPlayNetworking.registerGlobalReceiver(IssueTaskC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				return;
			}
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server())
						.ensureCompanionForPlayer(player);
				if (companion != null) {
					companion.issueOrder(player, payload.taskId(), payload.params());
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(CancelTaskC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				return;
			}
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				WorldCompanionManager.get(context.server())
						.findLoadedCompanion(context.server(), player.getUUID())
						.ifPresent(companion -> companion.cancelOrders(player));
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SubmitRequestC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				return;
			}
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server())
						.ensureCompanionForPlayer(player);
				if (companion != null) {
					companion.submitRequest(player, payload.requestId(), payload.params());
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(OpenInventoryC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				return;
			}
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server())
						.ensureCompanionForPlayer(player);
				if (companion != null) {
					companion.openInventoryMenu(player);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SetStanceC2SPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != PROTOCOL_VERSION) {
				return;
			}
			ServerPlayer player = context.player();
			CompanionStance requested = CompanionStance.fromName(payload.stanceName());
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server())
						.ensureCompanionForPlayer(player);
				if (companion != null) {
					companion.setStanceFromOwner(player, requested);
				}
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

	public static void sendOpenMenu(ServerPlayer player, CompanionEntity companion) {
		if (ServerPlayNetworking.canSend(player, OpenCompanionMenuS2CPayload.TYPE)) {
			String activeSummary = companion.requestQueue().activeRequest()
					.map(r -> "Ask: " + r.instance().requestId())
					.orElseGet(() -> companion.taskQueue().activeTask()
							.map(t -> t.taskId().toString())
							.orElse(companion.taskQueue().lastStatusMessage()));
			int totalItems = companion.inventory().countTotalItems() + companion.getMainHandItem().getCount();
			ServerPlayNetworking.send(player, new OpenCompanionMenuS2CPayload(
					PROTOCOL_VERSION,
					companion.getId(),
					companion.profile(),
					activeSummary,
					totalItems,
					companion.stance().serializedName(),
					companion.vitals().snapshot().foodLevel()));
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
