package com.soulmate.network;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.RelationshipMemory;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.ai.mind.home.HomeAttachmentMemory;
import com.soulmate.ai.mind.reaction.ReactionHistoryMemory;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.dialogue.AiProviderAutoDetector;
import com.soulmate.core.dialogue.AiSecretResolver;
import com.soulmate.core.dialogue.DialogueService;
import com.soulmate.core.dialogue.nlu.LocalizedTargetResolver;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.interaction.InteractionDirector;
import com.soulmate.core.menu.CompanionEquipmentMenu;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.state.WorldCompanionManager;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class SoulMateNetworking {
	public static final int PROTOCOL_VERSION = 16;

	private SoulMateNetworking() {
	}

	private static java.util.Map<String, String> resolveLocalizedParams(java.util.Map<String, String> raw) {
		if (raw == null || raw.isEmpty()) {
			return raw;
		}
		java.util.Map<String, String> out = new java.util.LinkedHashMap<>(raw);
		if (out.containsKey("target")) {
			out.put("target", LocalizedTargetResolver.resolveOrderParamOrKeep(out.get("target")));
		}
		if (out.containsKey("item")) {
			out.put("item", LocalizedTargetResolver.resolveOrderParamOrKeep(out.get("item")));
		}
		return out;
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
		PayloadTypeRegistry.clientboundPlay().register(ProfileSyncS2CPayload.TYPE, ProfileSyncS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SkinDataS2CPayload.TYPE, SkinDataS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SkinRequestStatusS2CPayload.TYPE, SkinRequestStatusS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PlayCompanionVoiceS2CPayload.TYPE, PlayCompanionVoiceS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CompanionUiSyncS2CPayload.TYPE, CompanionUiSyncS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LearningMomentS2CPayload.TYPE, LearningMomentS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CompanionReactionS2CPayload.TYPE, CompanionReactionS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PlayCompanionClipS2CPayload.TYPE, PlayCompanionClipS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenAnimPreviewS2CPayload.TYPE, OpenAnimPreviewS2CPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(InteractionFeedbackS2CPayload.TYPE, InteractionFeedbackS2CPayload.STREAM_CODEC);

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
		PayloadTypeRegistry.serverboundPlay().register(RequestMenuOpenC2SPayload.TYPE, RequestMenuOpenC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(WaypointGotoC2SPayload.TYPE, WaypointGotoC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ToggleGiftC2SPayload.TYPE, ToggleGiftC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(UnlockSkillC2SPayload.TYPE, UnlockSkillC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SendChatMessageC2SPayload.TYPE, SendChatMessageC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SaveCharacterAxesC2SPayload.TYPE, SaveCharacterAxesC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(UpdateConfigC2SPayload.TYPE, UpdateConfigC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ManageHomeC2SPayload.TYPE, ManageHomeC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SaveApiKeyC2SPayload.TYPE, SaveApiKeyC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ToggleReactionQuietC2SPayload.TYPE, ToggleReactionQuietC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetAiModeC2SPayload.TYPE, SetAiModeC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CompanionTactileC2SPayload.TYPE, CompanionTactileC2SPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TriggerInteractionC2SPayload.TYPE, TriggerInteractionC2SPayload.STREAM_CODEC);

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
					companion.issueOrder(player, payload.taskId(), resolveLocalizedParams(payload.params()));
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
				WorldCompanionManager manager = WorldCompanionManager.get(context.server());
				manager.clearTaskQueue(player.getUUID());
				manager.findLoadedCompanion(context.server(), player.getUUID())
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
					companion.submitRequest(player, payload.requestId(), resolveLocalizedParams(payload.params()));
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

		ServerPlayNetworking.registerGlobalReceiver(RequestMenuOpenC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion != null) {
					sendOpenMenu(player, companion);
				} else {
					player.sendSystemMessage(Component.translatable("message.soulmate.command.no_companion"));
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(WaypointGotoC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			String wpName = payload.waypointName();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion == null) {
					return;
				}
				companion.brain().memoryStore().peek(WaypointMemory.TYPE)
						.flatMap(wm -> wm.getWaypoint(wpName))
						.ifPresentOrElse(wp -> {
							companion.gotoWaypoint(player, wp);
							sendUiSync(player, companion, false);
						}, () -> player.sendSystemMessage(Component.translatable("message.soulmate.waypoint.not_found", wpName)));
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(ToggleGiftC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			int slot = payload.slotIndex();
			context.server().execute(() -> {
				if (!(player.containerMenu instanceof CompanionEquipmentMenu menu)
						|| !menu.stillValid(player)
						|| slot < 0 || slot >= CompanionEquipmentMenu.COMPANION_SLOTS) {
					return;
				}
				ItemStack stack = menu.container().getItem(slot);
				if (stack.isEmpty()) {
					return;
				}
				boolean nextGift = !ItemPolicy.isPersonalGift(stack);
				ItemPolicy.setPersonalGift(stack, nextGift);
				menu.container().setChanged();
				if (nextGift && menu.container() instanceof com.soulmate.core.component.CompanionInventoryContainer cic) {
					cic.companion().brain().memoryStore().get(RelationshipMemory.TYPE)
							.rememberGift(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
				}
				menu.broadcastChanges();
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(UnlockSkillC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			var skillId = payload.skillId();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion != null && companion.unlockSkill(player, skillId)) {
					sendUiSync(player, companion, false);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SendChatMessageC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)) {
				return;
			}
			String msg = payload.message();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion == null) {
					player.sendSystemMessage(Component.translatable("message.soulmate.command.no_companion"));
					return;
				}
				DialogueService.submitPlayerMessage(player, companion, msg);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SaveCharacterAxesC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			var axes = payload.toAxes();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion != null) {
					companion.brain().memoryStore().get(EmotionPersonalityMemory.TYPE).setAxes(axes);
					companion.syncStateToManagerNow();
					sendUiSync(player, companion, false);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(UpdateConfigC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			String rawJson = payload.configJson();
			context.server().execute(() -> {
				var srv = context.server();
				boolean allowed = !srv.isDedicatedServer()
						|| player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
				if (!allowed) {
					return;
				}
				SoulMateConfig updated = SoulMateConfig.applyJsonAndSave(SoulMateMod.configFilePath(), rawJson);
				player.sendSystemMessage(Component.translatable("command.soulmate.config_reloaded", updated.aiMode()));
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SaveApiKeyC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			String rawKey = payload.apiKey() != null ? payload.apiKey().trim() : "";
			context.server().execute(() -> {
				var srv = context.server();
				boolean allowed = !srv.isDedicatedServer()
						|| player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
				if (!allowed) {
					return;
				}
				if (rawKey.isEmpty()) {
					AiSecretResolver.saveApiKey("");
					SoulMateConfig updated = SoulMateConfig.current().withAiMode("auto");
					SoulMateConfig.applyJsonAndSave(SoulMateMod.configFilePath(), updated.toJsonString());
					player.sendSystemMessage(Component.translatable("message.soulmate.api_key_cleared"));
					return;
				}
				if (!AiSecretResolver.saveApiKey(rawKey)) {
					player.sendSystemMessage(Component.translatable("message.soulmate.api_key_save_failed"));
					return;
				}
				var detectedOpt = AiProviderAutoDetector.detect(rawKey);
				SoulMateConfig cur = SoulMateConfig.current();
				SoulMateConfig updated;
				if (detectedOpt.isPresent()) {
					var det = detectedOpt.get();
					updated = cur.withAiApiProvider("api", det.endpointUrl(), det.defaultModel());
					SoulMateConfig.applyJsonAndSave(SoulMateMod.configFilePath(), updated.toJsonString());
					player.sendSystemMessage(Component.translatable(
							"message.soulmate.api_key_connected", det.displayName(), det.defaultModel()));
				} else {
					updated = cur.withAiMode("api");
					SoulMateConfig.applyJsonAndSave(SoulMateMod.configFilePath(), updated.toJsonString());
					player.sendSystemMessage(Component.translatable(
							"message.soulmate.api_key_connected_custom", updated.aiApiModel()));
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(ManageHomeC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			String action = payload.action();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion == null) {
					return;
				}
				if (ManageHomeC2SPayload.ACTION_GOTO_HOME.equalsIgnoreCase(action)) {
					WaypointMemory wm = companion.brain().memoryStore().get(WaypointMemory.TYPE);
					var homeOpt = companion.brain().memoryStore().get(HomeAttachmentMemory.TYPE).activeHome();
					homeOpt.ifPresent(pos -> wm.rememberWaypoint("home", pos, companion.level().getGameTime()));
					wm.getWaypoint("home").ifPresentOrElse(
							wp -> companion.gotoWaypoint(player, wp),
							() -> player.sendSystemMessage(Component.translatable("message.soulmate.waypoint.not_found", "home")));
					sendUiSync(player, companion, false);
				} else if (ManageHomeC2SPayload.ACTION_RESET_HOME.equalsIgnoreCase(action)) {
					companion.brain().memoryStore().get(HomeAttachmentMemory.TYPE).resetHome();
					companion.syncStateToManagerNow();
					player.sendSystemMessage(Component.translatable("message.soulmate.home_reset", companion.profile().name()));
					sendUiSync(player, companion, false);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(ToggleReactionQuietC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			boolean quiet = payload.quietMode();
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion == null) {
					return;
				}
				companion.brain().memoryStore().get(ReactionHistoryMemory.TYPE).arbiter().setQuietMode(quiet);
				player.sendSystemMessage(Component.translatable(
						quiet ? "message.soulmate.reactions_quiet_on" : "message.soulmate.reactions_quiet_off"));
				sendUiSync(player, companion, false);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SetAiModeC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			String requested = payload.aiMode();
			context.server().execute(() -> {
				var srv = context.server();
				boolean allowed = !srv.isDedicatedServer()
						|| player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
				if (!allowed) {
					return;
				}
				SoulMateConfig updated = SoulMateConfig.current().withAiMode(requested);
				SoulMateConfig.applyJsonAndSave(SoulMateMod.configFilePath(), updated.toJsonString());
				player.sendSystemMessage(Component.translatable("message.soulmate.ai_mode_switched", updated.aiMode()));
				CompanionEntity companion = WorldCompanionManager.get(srv).resolveExistingCompanion(player);
				if (companion != null) {
					sendUiSync(player, companion, false);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(CompanionTactileC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion != null && companion.getId() == payload.companionEntityId()) {
					InteractionDirector.handleTactile(player, companion, payload.interactionId(), payload.progress());
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(TriggerInteractionC2SPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!checkProtocolVersion(payload.protocolVersion(), player)
					|| !PacketRateLimiter.allow(player.getUUID(), PacketRateLimiter.Category.GENERAL)) {
				return;
			}
			context.server().execute(() -> {
				CompanionEntity companion = WorldCompanionManager.get(context.server()).resolveExistingCompanion(player);
				if (companion != null) {
					InteractionDirector.startCutscene(player, companion, payload.interactionId());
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
		if (ServerPlayNetworking.canSend(player, CompanionUiSyncS2CPayload.TYPE)) {
			ServerPlayNetworking.send(player, new CompanionUiSyncS2CPayload(
					PROTOCOL_VERSION, true, CompanionUiSnapshot.capture(companion)));
		}
	}

	public static void sendUiSync(ServerPlayer player, CompanionEntity companion, boolean openScreen) {
		if (player != null && ServerPlayNetworking.canSend(player, CompanionUiSyncS2CPayload.TYPE)) {
			ServerPlayNetworking.send(player, new CompanionUiSyncS2CPayload(
					PROTOCOL_VERSION, openScreen, CompanionUiSnapshot.capture(companion)));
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

	public static void broadcastPlayClip(CompanionEntity companion, net.minecraft.resources.Identifier clipId, float durationSec, float weight) {
		if (companion == null || clipId == null || !(companion.level() instanceof ServerLevel level)) {
			return;
		}
		PlayCompanionClipS2CPayload payload = new PlayCompanionClipS2CPayload(
				PROTOCOL_VERSION, companion.getId(), clipId, durationSec, weight);
		Set<ServerPlayer> recipients = new HashSet<>(PlayerLookup.tracking(companion));
		UUID ownerUuid = companion.ownerUuid();
		if (ownerUuid != null) {
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerUuid);
			if (owner != null && owner.level() == level) {
				recipients.add(owner);
			}
		}
		for (ServerPlayer player : recipients) {
			if (ServerPlayNetworking.canSend(player, PlayCompanionClipS2CPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	public static void sendOpenAnimPreview(ServerPlayer player) {
		if (player != null && ServerPlayNetworking.canSend(player, OpenAnimPreviewS2CPayload.TYPE)) {
			ServerPlayNetworking.send(player, new OpenAnimPreviewS2CPayload(PROTOCOL_VERSION));
		}
	}
}
