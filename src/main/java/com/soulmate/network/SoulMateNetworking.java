package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.state.WorldCompanionManager;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class SoulMateNetworking {
	public static final int PROTOCOL_VERSION = 5;

	private SoulMateNetworking() {
	}

	private static boolean checkProtocolVersion(int received, ServerPlayer player) {
		if (received == PROTOCOL_VERSION) {
			return true;
		}
		SoulMateMod.LOGGER.warn("Protocol mismatch from {} (client={}, server={})",
				player.getName().getString(), received, PROTOCOL_VERSION);
		player.sendSystemMessage(Component.translatable(
				"message.soulmate.protocol_mismatch",
				Integer.toString(received), Integer.toString(PROTOCOL_VERSION)));
		return false;
	}

	public static void registerCommon() {
		// S2C payloads
		PayloadTypeRegistry.clientboundPlay().register(OpenOnboardingS2CPayload.TYPE, OpenOnboardingS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenCompanionMenuS2CPayload.TYPE, OpenCompanionMenuS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ProfileSyncS2CPayload.TYPE, ProfileSyncS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SkinDataS2CPayload.TYPE, SkinDataS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SkinRequestStatusS2CPayload.TYPE, SkinRequestStatusS2CPayload.STREAM_CODEC);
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
		PayloadTypeRegistry.serverboundPlay().register(DismissCompanionC2SPayload.TYPE, DismissCompanionC2SPayload.STREAM_CODEC);

		ServerPlayNetworking.registerGlobalReceiver(SaveProfileC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() ->
					WorldCompanionManager.get(context.server()).applyProfileUpdate(player, payload.profile()));
		});

		ServerPlayNetworking.registerGlobalReceiver(UploadSkinC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)) {
				return;
			}
			if (!PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.SKIN_UPLOAD)) {
				context.server().execute(() -> {
					player.sendSystemMessage(Component.translatable("message.soulmate.skin_rate_limited"));
					if (ServerPlayNetworking.canSend(player, SkinRequestStatusS2CPayload.TYPE)) {
						ServerPlayNetworking.send(player, new SkinRequestStatusS2CPayload(
								PROTOCOL_VERSION, "", SkinRequestStatusS2CPayload.STATUS_UPLOAD_REJECTED));
					}
				});
				return;
			}
			UUID playerUuid = player.getUUID();
			String playerName = player.getName().getString();
			MinecraftServer server = context.server();
			Path skinsDir = ServerSkinStorage.skinsDir(server);
			byte[] raw = payload.pngBytes();

			ServerSkinStorage.saveValidatedAsync(skinsDir, raw).whenComplete((saved, error) -> server.execute(() -> {
				ServerPlayer onlineOwner = server.getPlayerList().getPlayer(playerUuid);
				if (error != null) {
					Throwable cause = error.getCause() != null ? error.getCause() : error;
					SoulMateMod.LOGGER.warn("Rejected invalid skin upload from {}: {}", playerName, cause.getMessage());
					if (onlineOwner != null) {
						onlineOwner.sendSystemMessage(
								Component.translatable("message.soulmate.invalid_skin", String.valueOf(cause.getMessage())));
					}
					return;
				}
				SkinDataS2CPayload response = new SkinDataS2CPayload(
						PROTOCOL_VERSION, saved.sha256Hex(), saved.pngBytes());
				Set<ServerPlayer> recipients = new HashSet<>();
				if (onlineOwner != null) {
					recipients.add(onlineOwner);
				}
				WorldCompanionManager.get(server).findLoadedCompanion(server, playerUuid)
						.ifPresent(companion -> recipients.addAll(PlayerLookup.tracking(companion)));
				for (ServerPlayer recipient : recipients) {
					if (ServerPlayNetworking.canSend(recipient, SkinDataS2CPayload.TYPE)) {
						ServerPlayNetworking.send(recipient, response);
					}
				}
				SoulMateMod.LOGGER.info("Saved uploaded companion skin {} ({} bytes) from {}",
						saved.sha256Hex(), saved.pngBytes().length, playerName);
			}));
		});

		ServerPlayNetworking.registerGlobalReceiver(RequestSkinC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)) {
				return;
			}
			String sha = payload.sha256Hex();
			if (!PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.SKIN_REQUEST)) {
				context.server().execute(() -> {
					if (ServerPlayNetworking.canSend(player, SkinRequestStatusS2CPayload.TYPE)) {
						ServerPlayNetworking.send(player, new SkinRequestStatusS2CPayload(
								PROTOCOL_VERSION, sha, SkinRequestStatusS2CPayload.STATUS_RATE_LIMITED));
					}
				});
				return;
			}
			UUID playerUuid = player.getUUID();
			MinecraftServer server = context.server();
			Path skinsDir = ServerSkinStorage.skinsDir(server);

			ServerSkinStorage.loadAsync(skinsDir, sha).thenAccept(bytesOpt -> server.execute(() -> {
				ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
				if (online == null) {
					return;
				}
				if (bytesOpt.isPresent() && ServerPlayNetworking.canSend(online, SkinDataS2CPayload.TYPE)) {
					ServerPlayNetworking.send(online, new SkinDataS2CPayload(PROTOCOL_VERSION, sha, bytesOpt.get()));
				} else if (ServerPlayNetworking.canSend(online, SkinRequestStatusS2CPayload.TYPE)) {
					ServerPlayNetworking.send(online, new SkinRequestStatusS2CPayload(
							PROTOCOL_VERSION, sha, SkinRequestStatusS2CPayload.STATUS_NOT_FOUND));
				}
			}));
		});

		ServerPlayNetworking.registerGlobalReceiver(IssueTaskC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server())
						.resolveExistingCompanion(player);
				if (companion != null) {
					companion.issueOrder(player, payload.taskId(), payload.params());
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(CancelTaskC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() -> {
				WorldCompanionManager.get(context.server())
						.findLoadedCompanion(context.server(), player.getUUID())
						.ifPresent(companion -> companion.cancelOrders(player));
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SubmitRequestC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server())
						.resolveExistingCompanion(player);
				if (companion != null) {
					companion.submitRequest(player, payload.requestId(), payload.params());
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(OpenInventoryC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server())
						.resolveExistingCompanion(player);
				if (companion != null) {
					companion.openInventoryMenu(player);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SetStanceC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			CompanionStance requested = CompanionStance.fromName(payload.stanceName());
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server())
						.resolveExistingCompanion(player);
				if (companion != null) {
					companion.setStanceFromOwner(player, requested);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(DismissCompanionC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() -> WorldCompanionManager.get(context.server()).dismissCompanion(player));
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
		Set<ServerPlayer> recipients = new HashSet<>(PlayerLookup.tracking(companion));
		UUID ownerUuid = companion.ownerUuid();
		if (ownerUuid != null) {
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerUuid);
			if (owner != null && owner.level() == level) {
				recipients.add(owner);
			}
		}
		for (ServerPlayer player : recipients) {
			if (ServerPlayNetworking.canSend(player, ProfileSyncS2CPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}
}
