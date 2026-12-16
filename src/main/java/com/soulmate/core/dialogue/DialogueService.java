package com.soulmate.core.dialogue;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueProvider;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.api.dialogue.DialogueToolSpec;
import com.soulmate.api.dialogue.DialogueTurn;
import com.soulmate.api.dialogue.nlu.NluIntentFamily;
import com.soulmate.api.dialogue.nlu.NluParseResult;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.api.mind.MemoryQueryFacade;
import com.soulmate.api.mind.emotion.DialogueTone;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.dialogue.nlu.CompositionalNluEngine;
import com.soulmate.core.dialogue.nlu.EmotionAwareReplyComposer;
import com.soulmate.api.interaction.CompanionInteractionDefinition;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.interaction.InteractionDirector;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.network.PacketRateLimiter;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.DialogueProviderRegistry;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Asynchronous companion dialogue orchestrator.
 * Captures an immutable {@link DialogueContext} on the server thread, executes provider calls
 * on a bounded daemon thread pool with rate-limiting and timeouts, and applies validated
 * {@link IntentBridge} actions back on the main server thread.
 */
public final class DialogueService {
	public static final int MAX_PLAYER_MESSAGE_LENGTH = 280;

	private static final Set<UUID> IN_FLIGHT = ConcurrentHashMap.newKeySet();
	private static final Semaphore CONCURRENCY_CAP = new Semaphore(8);
	private static volatile ExecutorService executor;

	private DialogueService() {
	}

	private static synchronized ExecutorService executor() {
		if (executor == null || executor.isShutdown()) {
			executor = Executors.newVirtualThreadPerTaskExecutor();
		}
		return executor;
	}

	public static synchronized void shutdown() {
		IN_FLIGHT.clear();
		if (executor != null) {
			executor.shutdownNow();
			executor = null;
		}
	}

	public static void clearPlayer(UUID playerUuid) {
		if (playerUuid != null) {
			IN_FLIGHT.remove(playerUuid);
		}
	}

	/**
	 * Entry point called from the server thread ({@code @<Name>}, {@code /sm}, or {@code ChatUiTab}).
	 */
	public static boolean submitPlayerMessage(ServerPlayer owner, CompanionEntity companion, String rawMessage) {
		if (owner == null || companion == null || rawMessage == null) {
			return false;
		}
		String message = rawMessage.trim();
		if (message.isEmpty()) {
			return false;
		}
		if (message.length() > MAX_PLAYER_MESSAGE_LENGTH) {
			message = message.substring(0, MAX_PLAYER_MESSAGE_LENGTH);
		}
		if (!SoulMateEvents.fireBeforeDialogueTurn(companion.asView(), message)) {
			return false;
		}
		UUID ownerUuid = owner.getUUID();
		if (!PacketRateLimiter.allow(ownerUuid, PacketRateLimiter.Category.DIALOGUE)) {
			owner.sendSystemMessage(Component.translatable("message.soulmate.chat.rate_limited"));
			return false;
		}
		if (!IN_FLIGHT.add(ownerUuid)) {
			owner.sendSystemMessage(Component.translatable("message.soulmate.chat.busy", companion.profile().name()));
			return false;
		}

		// Record player turn in memory immediately & sync open UI
		DialogueHistoryMemory history = companion.brain().memoryStore().get(DialogueHistoryMemory.TYPE);
		DialogueContext context = captureContext(owner, companion, history, message);
		history.append(DialogueTurn.SPEAKER_PLAYER, message, null);
		SoulMateNetworking.sendUiSync(owner, companion, false);

		MinecraftServer server = owner.level().getServer();
		SoulMateConfig cfg = SoulMateConfig.current();
		SoulMateRegistriesImpl registries = SoulMateRegistriesImpl.instance();

		// Stage 15: Local-first zero-latency NLU fast-path for clear orders, stances & social interactions
		if (cfg.dialogueAndNlu().nluLocalFirstForCommands()) {
			NluParseResult localNlu = CompositionalNluEngine.parse(message, cfg.dialogueAndNlu().nluFuzzyTypoTolerance());
			if (localNlu.isRecognized() && localNlu.family().isActionable()) {
				IN_FLIGHT.remove(ownerUuid);
				EmotionPersonalityMemory emoMem = companion.brain().memoryStore().get(EmotionPersonalityMemory.TYPE);
				if (localNlu.family().isInteraction()) {
					Identifier interId = mapInteractionId(localNlu.family());
					if (interId != null) {
						InteractionDirector.startCutscene(owner, companion, interId);
					} else {
						applyChatSocialEmotionEffect(localNlu.family(), emoMem);
					}
				} else {
					applyChatSocialEmotionEffect(localNlu.family(), emoMem);
				}
				DialogueTone tone = emoMem.dialogueTone();
				EmotionType domEmo = emoMem.dominantEmotion();
				String replyText = EmotionAwareReplyComposer.compose(localNlu, context, tone, domEmo);
				IntentBridge.ValidationResult validation = IntentBridge.validateIntent(
						localNlu.actionIntent(),
						registries.tasks(),
						registries.requests(),
						companion.skills().unlockedSkills());
				boolean executedAction = false;
				if (validation.status() == IntentBridge.ValidationStatus.LOCKED_SKILL) {
					String missingList = String.join(", ",
							validation.missingSkills().stream().map(Identifier::getPath).toList());
					Component lockedNotice = Component.translatable("message.soulmate.chat.skill_locked", missingList);
					replyText = replyText + " (" + lockedNotice.getString() + ")";
					CompanionVoiceService.play(companion, VoiceEvent.DECLINE);
				} else if (validation.isExecutable()) {
					executedAction = IntentBridge.executeOnServer(owner, companion, validation);
				}
				history.append(DialogueTurn.SPEAKER_COMPANION, replyText, "soulmate:nlu_v2");
				companion.syncStateToManagerNow();
				owner.sendSystemMessage(Component.literal("<" + companion.profile().name() + "> ")
						.withStyle(ChatFormatting.GOLD)
						.append(Component.literal(replyText).withStyle(ChatFormatting.WHITE)));
				if (!executedAction && validation.status() != IntentBridge.ValidationStatus.LOCKED_SKILL) {
					CompanionVoiceService.play(companion, VoiceEvent.AGREE);
				}
				SoulMateNetworking.sendUiSync(owner, companion, false);
				return true;
			}
		}

		resolveAsync(context, registries.dialogueProviders(), cfg.aiMode(), cfg.aiTimeoutSeconds())
				.whenComplete((response, error) -> server.execute(() -> {
					IN_FLIGHT.remove(ownerUuid);
					ServerPlayer onlineOwner = server.getPlayerList().getPlayer(ownerUuid);
					if (onlineOwner == null || onlineOwner.isRemoved()) {
						return;
					}
					DialogueResponse finalResponse = (error == null && response != null)
							? response
							: new OfflineFallbackProvider().respond(context);
					if ("api".equalsIgnoreCase(cfg.aiMode())
							&& OfflineFallbackProvider.ID.toString().equals(finalResponse.providerId())) {
						String reason = !AiSecretResolver.resolveApiKey().isPresent()
								? "API key not set (open [K] -> [⚙] -> Chat & NLU)"
								: (error != null ? String.valueOf(error.getMessage()) : "API request failed (see latest.log)");
						onlineOwner.sendSystemMessage(Component.literal("[SoulMate AI] Fallback -> offline: " + reason)
								.withStyle(ChatFormatting.GRAY));
					}

					CompanionEntity liveCompanion = WorldCompanionManager.get(server)
							.findLoadedCompanion(server, ownerUuid)
							.orElse(null);
					if (liveCompanion == null || liveCompanion.isRemoved()) {
						// Still deliver text reply even if companion is temporarily respawning
						String fallbackText = finalResponse.replyText().isBlank()
								? ("ru".equalsIgnoreCase(context.languageCode()) ? "Скоро вернусь!" : "I'll be right back!")
								: finalResponse.replyText();
						onlineOwner.sendSystemMessage(Component.literal("<" + context.companionName() + "> ")
								.withStyle(ChatFormatting.GOLD)
								.append(Component.literal(fallbackText).withStyle(ChatFormatting.WHITE)));
						return;
					}

					IntentBridge.ValidationResult validation = IntentBridge.validateIntent(
							finalResponse.intent(),
							registries.tasks(),
							registries.requests(),
							liveCompanion.skills().unlockedSkills());

					String replyText = finalResponse.replyText();
					boolean executedAction = false;
					if (validation.status() == IntentBridge.ValidationStatus.LOCKED_SKILL) {
						String missingList = String.join(", ",
								validation.missingSkills().stream().map(Identifier::getPath).toList());
						Component lockedNotice = Component.translatable("message.soulmate.chat.skill_locked", missingList);
						replyText = replyText.isBlank()
								? lockedNotice.getString()
								: replyText + " (" + lockedNotice.getString() + ")";
						CompanionVoiceService.play(liveCompanion, VoiceEvent.DECLINE);
					} else if (validation.isExecutable()) {
						executedAction = IntentBridge.executeOnServer(onlineOwner, liveCompanion, validation);
					}

					if (replyText.isBlank()) {
						replyText = "ru".equalsIgnoreCase(context.languageCode()) ? "Понял тебя!" : "Got it!";
					}

					DialogueHistoryMemory liveHistory = liveCompanion.brain().memoryStore().get(DialogueHistoryMemory.TYPE);
					liveHistory.append(DialogueTurn.SPEAKER_COMPANION, replyText, finalResponse.providerId());
					liveCompanion.syncStateToManagerNow();

					// Deliver formatted chat message to owner
					Component chatLine = Component.literal("<" + liveCompanion.profile().name() + "> ")
							.withStyle(ChatFormatting.GOLD)
							.append(Component.literal(replyText).withStyle(ChatFormatting.WHITE));
					onlineOwner.sendSystemMessage(chatLine);

					if (!executedAction && validation.status() != IntentBridge.ValidationStatus.LOCKED_SKILL) {
						CompanionVoiceService.play(liveCompanion, VoiceEvent.GREETING);
					}
					SoulMateNetworking.sendUiSync(onlineOwner, liveCompanion, false);
				}));
		return true;
	}

	private static Identifier mapInteractionId(NluIntentFamily family) {
		return switch (family) {
			case INTERACT_HUG -> CompanionInteractionDefinition.HUG;
			case INTERACT_HIGH_FIVE -> CompanionInteractionDefinition.HIGH_FIVE;
			case INTERACT_GIVE_GIFT -> CompanionInteractionDefinition.GIVE_GIFT;
			case INTERACT_DANCE -> CompanionInteractionDefinition.DANCE_TOGETHER;
			case INTERACT_SIT_CAMPFIRE -> CompanionInteractionDefinition.SIT_BY_CAMPFIRE;
			case INTERACT_SHARE_MEAL -> CompanionInteractionDefinition.SHARE_MEAL;
			case INTERACT_CHEER_UP -> CompanionInteractionDefinition.CHEER_UP;
			case INTERACT_APOLOGIZE -> CompanionInteractionDefinition.APOLOGIZE;
			case INTERACT_PET_HEAD -> CompanionInteractionDefinition.PET_HEAD;
			case INTERACT_PINCH_CHEEK -> CompanionInteractionDefinition.PINCH_CHEEK;
			case INTERACT_PAT_SHOULDER -> CompanionInteractionDefinition.PAT_SHOULDER;
			case INTERACT_RUFFLE_HAIR -> CompanionInteractionDefinition.RUFFLE_HAIR;
			default -> null;
		};
	}

	private static void applyChatSocialEmotionEffect(NluIntentFamily family, EmotionPersonalityMemory emo) {
		if (emo == null || family == null) {
			return;
		}
		switch (family) {
			case INTERACT_APOLOGIZE -> {
				emo.applyDelta(EmotionType.OFFENDED, -0.45f, "owner_apologized");
				emo.applyDelta(EmotionType.ANGER, -0.35f, "owner_apologized");
				emo.applyDelta(EmotionType.GRATITUDE, 0.14f, "owner_apologized");
			}
			case INTERACT_CHEER_UP -> {
				emo.applyDelta(EmotionType.SADNESS, -0.30f, "owner_cheered_up");
				emo.applyDelta(EmotionType.DEPRESSION, -0.25f, "owner_cheered_up");
				emo.applyDelta(EmotionType.JOY, 0.18f, "owner_cheered_up");
			}
			case INTERACT_HUG -> {
				emo.applyDelta(EmotionType.AFFECTION, 0.22f, "owner_hug");
				emo.applyDelta(EmotionType.LONELINESS, -0.30f, "owner_hug");
				emo.applyDelta(EmotionType.SADNESS, -0.18f, "owner_hug");
			}
			case INTERACT_HIGH_FIVE, INTERACT_DANCE -> {
				emo.applyDelta(EmotionType.JOY, 0.16f, "owner_playful");
				emo.applyDelta(EmotionType.PLAYFULNESS, 0.18f, "owner_playful");
			}
			case INTERACT_PET_HEAD, INTERACT_PAT_SHOULDER, INTERACT_RUFFLE_HAIR -> {
				emo.applyDelta(EmotionType.AFFECTION, 0.14f, "owner_tactile");
				emo.applyDelta(EmotionType.JOY, 0.12f, "owner_tactile");
			}
			default -> {
			}
		}
	}

	/**
	 * Pure asynchronous provider resolution with ordered fallback and timeout enforcement.
	 */
	public static CompletableFuture<DialogueResponse> resolveAsync(
			DialogueContext context,
			DialogueProviderRegistry registry,
			String aiMode,
			int timeoutSeconds) {
		List<DialogueProvider> candidates = selectProviders(registry, aiMode);
		if (candidates.isEmpty()) {
			return CompletableFuture.completedFuture(new OfflineFallbackProvider().respond(context));
		}
		CompletableFuture<DialogueResponse> future = CompletableFuture.supplyAsync(() -> {
			long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.max(3, timeoutSeconds));
			boolean acquired = false;
			try {
				acquired = CONCURRENCY_CAP.tryAcquire(Math.max(1, timeoutSeconds), TimeUnit.SECONDS);
				if (!acquired) {
					return new OfflineFallbackProvider().respond(context);
				}
				for (DialogueProvider provider : candidates) {
					if (!provider.isAvailable()) {
						continue;
					}
					if (!"offline".equalsIgnoreCase(provider.modeKey()) && System.nanoTime() >= deadlineNanos) {
						continue;
					}
					try {
						DialogueResponse resp = provider.respond(context);
						if (resp != null && (!resp.replyText().isBlank() || resp.intent().isActionable())) {
							return resp;
						}
					} catch (Exception e) {
						SoulMateMod.LOGGER.warn("DialogueProvider {} failed ({}): {} — trying next fallback.",
								provider.id(), e.getClass().getSimpleName(), e.getMessage());
					}
				}
				return new OfflineFallbackProvider().respond(context);
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
				return new OfflineFallbackProvider().respond(context);
			} finally {
				if (acquired) {
					CONCURRENCY_CAP.release();
				}
			}
		}, executor());

		return future
				.orTimeout(Math.max(3, timeoutSeconds), TimeUnit.SECONDS)
				.exceptionally(ex -> new OfflineFallbackProvider().respond(context));
	}

	public static List<DialogueProvider> selectProviders(DialogueProviderRegistry registry, String aiMode) {
		if (registry == null) {
			return List.of();
		}
		String mode = aiMode != null ? aiMode.trim().toLowerCase(Locale.ROOT) : "auto";
		List<DialogueProvider> ordered = registry.allOrdered();
		if ("offline".equals(mode)) {
			List<DialogueProvider> onlyOffline = new ArrayList<>();
			for (DialogueProvider p : ordered) {
				if ("offline".equalsIgnoreCase(p.modeKey())) {
					onlyOffline.add(p);
				}
			}
			return List.copyOf(onlyOffline);
		}

		// Primary -> Secondary -> Offline fallback strictly last (only if primary & secondary fail)
		String primaryMode = "local".equals(mode)
				? "local"
				: ("api".equals(mode) || AiSecretResolver.resolveApiKey().isPresent() ? "api" : "local");
		String secondaryMode = "api".equals(primaryMode) ? "local" : "api";

		List<DialogueProvider> selected = new ArrayList<>(ordered.size());
		addByMode(ordered, selected, primaryMode);
		addByMode(ordered, selected, secondaryMode);
		// Include any custom addon providers before offline fallback
		for (DialogueProvider p : ordered) {
			if (!"offline".equalsIgnoreCase(p.modeKey()) && !selected.contains(p)) {
				selected.add(p);
			}
		}
		// Offline fallback is ALWAYS strictly last
		addByMode(ordered, selected, "offline");
		return List.copyOf(selected);
	}

	private static void addByMode(List<DialogueProvider> source, List<DialogueProvider> target, String modeKey) {
		for (DialogueProvider p : source) {
			if (modeKey.equalsIgnoreCase(p.modeKey()) && !target.contains(p)) {
				target.add(p);
			}
		}
	}

	public static DialogueContext captureContext(
			ServerPlayer owner,
			CompanionEntity companion,
			DialogueHistoryMemory history,
			String playerMessage) {
		SoulMateRegistriesImpl registries = SoulMateRegistriesImpl.instance();
		Set<Identifier> unlockedSkills = companion.skills().unlockedSkills();
		List<DialogueToolSpec> tools = DialogueToolSchemaBuilder.buildTools(
				registries.tasks(), registries.requests(), unlockedSkills);

		MemoryQueryFacade query = companion.asView().mind().query();
		List<String> waypoints = companion.brain().memoryStore().peek(WaypointMemory.TYPE)
				.map(wm -> wm.allInActiveDimension().values().stream()
						.map(wp -> wp.name() + "|" + wp.pos().x() + "," + wp.pos().y() + "," + wp.pos().z())
						.toList())
				.orElse(List.of());

		String lang = detectLanguage(playerMessage);
		int maxHistory = SoulMateConfig.current().aiHistoryTurns();
		return new DialogueContext(
				companion.profile().name(),
				owner.getName().getString(),
				companion.profile().genderId().toString(),
				companion.brain().personality().toString(),
				companion.brain().describeStateForDialogue(),
				query.describeForDialogue(),
				query.bondTierName(),
				query.favoriteOwnerFood().orElse(""),
				unlockedSkills,
				waypoints,
				tools,
				history.recentTurns(maxHistory),
				playerMessage,
				lang);
	}

	public static String detectLanguage(String text) {
		if (text == null) {
			return "en";
		}
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c >= '\u0400' && c <= '\u04FF') {
				return "ru";
			}
		}
		return "en";
	}

	/**
	 * Extracts the message directed at a companion if the chat line starts with {@code @<CompanionName>}.
	 * Returns {@code null} if the message is not addressed to that companion.
	 */
	public static String extractMentionedMessage(String rawChat, String companionName) {
		if (rawChat == null || companionName == null || companionName.isBlank()) {
			return null;
		}
		String trimmed = rawChat.trim();
		String prefix = "@" + companionName.trim();
		if (trimmed.length() < prefix.length()) {
			return null;
		}
		if (!trimmed.regionMatches(true, 0, prefix, 0, prefix.length())) {
			return null;
		}
		if (trimmed.length() == prefix.length()) {
			return "привет";
		}
		char next = trimmed.charAt(prefix.length());
		if (next != ' ' && next != ',' && next != ':' && next != '!' && next != '?') {
			return null;
		}
		String body = trimmed.substring(prefix.length()).replaceFirst("^[,:\\s]+", "").trim();
		return body.isEmpty() ? "привет" : body;
	}
}
