package com.soulmate.core.interaction;

import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.interaction.CompanionInteractionDefinition;
import com.soulmate.api.interaction.InteractionKind;
import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.network.InteractionFeedbackS2CPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side Stage 17 Interaction Director:
 * manages all 4 tactile LMB-hold-and-aim interactions and 8 animated mini-cutscenes,
 * synchronizing Stage 16 JSON clips, particles, mutual gaze, personality-aware emotional effects,
 * and floating HUD emotion-feedback chips.
 */
public final class InteractionDirector {
	private static final double MAX_INTERACT_DIST_SQ = 4.5 * 4.5;
	private static final Map<UUID, Map<Identifier, Long>> COOLDOWNS = new ConcurrentHashMap<>();

	public record FeedbackSummary(String translationKey, int accentRgb) {
	}

	private InteractionDirector() {
	}

	public static void clearAll() {
		COOLDOWNS.clear();
	}

	public static boolean handleTactile(
			ServerPlayer player,
			CompanionEntity companion,
			Identifier interactionId,
			float progress) {
		if (!SoulMateConfig.current().interactionsAndAnim().tactileLmbInteractionsEnabled()) {
			return false;
		}
		if (player == null || companion == null || !companion.isAlive() || interactionId == null) {
			return false;
		}
		if (companion.distanceToSqr(player) > MAX_INTERACT_DIST_SQ) {
			return false;
		}
		Optional<CompanionInteractionDefinition> defOpt = SoulMateRegistriesImpl.instance().interactions().get(interactionId);
		if (defOpt.isEmpty() || defOpt.get().kind() != InteractionKind.TACTILE) {
			return false;
		}
		CompanionInteractionDefinition def = defOpt.get();
		ServerLevel level = (ServerLevel) companion.level();
		long now = level.getGameTime();

		// Mid-stroke visual preview (0.35..0.95): play clip + gentle look without firing completion cooldown
		if (progress < 0.98f) {
			companion.asView().body().lookAt(player.getX(), player.getEyeY(), player.getZ());
			SoulMateNetworking.broadcastPlayClip(companion, def.clipId(), def.durationSeconds(), 0.85f);
			return true;
		}

		if (isOnCooldown(companion.getUUID(), def.id(), now, def.cooldownTicks())) {
			return false;
		}
		markCooldown(companion.getUUID(), def.id(), now);
		return executeResolved(level, player, companion, def);
	}

	public static boolean startCutscene(ServerPlayer player, CompanionEntity companion, Identifier interactionId) {
		if (!SoulMateConfig.current().interactionsAndAnim().miniCutscenesEnabled()) {
			return false;
		}
		if (player == null || companion == null || !companion.isAlive() || interactionId == null) {
			return false;
		}
		if (companion.distanceToSqr(player) > 6.5 * 6.5) {
			return false;
		}
		Optional<CompanionInteractionDefinition> defOpt = SoulMateRegistriesImpl.instance().interactions().get(interactionId);
		if (defOpt.isEmpty()) {
			return false;
		}
		CompanionInteractionDefinition def = defOpt.get();
		ServerLevel level = (ServerLevel) companion.level();
		long now = level.getGameTime();
		if (isOnCooldown(companion.getUUID(), def.id(), now, def.cooldownTicks())) {
			return false;
		}
		markCooldown(companion.getUUID(), def.id(), now);
		return executeResolved(level, player, companion, def);
	}

	private static boolean executeResolved(
			ServerLevel level,
			ServerPlayer player,
			CompanionEntity companion,
			CompanionInteractionDefinition def) {
		companion.asView().body().lookAt(player.getX(), player.getEyeY(), player.getZ());
		SoulMateNetworking.broadcastPlayClip(companion, def.clipId(), def.durationSeconds(), 1.0f);

		EmotionPersonalityMemory emo = companion.brain().memoryStore().get(EmotionPersonalityMemory.TYPE);
		FeedbackSummary feedback = applyEmotionalEffect(def.id(), emo);
		companion.syncStateToManagerNow();

		ParticleOptions particle = particleFor(def.id());
		level.sendParticles(particle, companion.getX(), companion.getY() + 1.35, companion.getZ(),
				7, 0.35, 0.35, 0.35, 0.03);
		companion.asView().social().playVoice(voiceFor(def.id()));

		if (ServerPlayNetworking.canSend(player, InteractionFeedbackS2CPayload.TYPE)) {
			ServerPlayNetworking.send(player, new InteractionFeedbackS2CPayload(
					SoulMateNetworking.PROTOCOL_VERSION, def.id(), feedback.translationKey(), feedback.accentRgb()));
		}
		SoulMateNetworking.sendUiSync(player, companion, false);
		return true;
	}

	/**
	 * Pure-Java personality-aware emotional effect resolver (also directly unit-testable!).
	 */
	public static FeedbackSummary applyEmotionalEffect(Identifier interactionId, EmotionPersonalityMemory emo) {
		CharacterAxes axes = emo.axes();
		String path = interactionId.getPath();
		return switch (path) {
			case "pet_head" -> {
				emo.applyDelta(EmotionType.JOY, 0.16f, "tactile_pet_head");
				emo.applyDelta(EmotionType.AFFECTION, 0.18f, "tactile_pet_head");
				emo.applyDelta(EmotionType.ANXIETY, -0.14f, "tactile_pet_head");
				yield new FeedbackSummary("feedback.soulmate.pet_head", 0xFFE88FB4);
			}
			case "pinch_cheek" -> {
				if (emo.get(EmotionType.OFFENDED) >= 0.45f) {
					emo.applyDelta(EmotionType.ANGER, 0.10f, "tactile_pinch_cheek_annoyed");
					yield new FeedbackSummary("feedback.soulmate.pinch_cheek_annoyed", 0xFFE05A5A);
				}
				if (axes.sociability() < -0.2f) {
					emo.applyDelta(EmotionType.AFFECTION, 0.10f, "tactile_pinch_cheek_shy");
					emo.applyDelta(EmotionType.PLAYFULNESS, 0.08f, "tactile_pinch_cheek_shy");
					yield new FeedbackSummary("feedback.soulmate.pinch_cheek_shy", 0xFFE88FB4);
				}
				emo.applyDelta(EmotionType.PLAYFULNESS, 0.20f, "tactile_pinch_cheek");
				emo.applyDelta(EmotionType.JOY, 0.14f, "tactile_pinch_cheek");
				yield new FeedbackSummary("feedback.soulmate.pinch_cheek", 0xFFE6B84C);
			}
			case "pat_shoulder" -> {
				emo.applyDelta(EmotionType.PRIDE, 0.16f, "tactile_pat_shoulder");
				emo.applyDelta(EmotionType.GRATITUDE, 0.14f, "tactile_pat_shoulder");
				emo.applyDelta(EmotionType.SADNESS, -0.14f, "tactile_pat_shoulder");
				yield new FeedbackSummary("feedback.soulmate.pat_shoulder", 0xFF55C2D6);
			}
			case "ruffle_hair" -> {
				emo.applyDelta(EmotionType.JOY, 0.14f, "tactile_ruffle_hair");
				emo.applyDelta(EmotionType.PLAYFULNESS, 0.18f, "tactile_ruffle_hair");
				yield new FeedbackSummary("feedback.soulmate.ruffle_hair", 0xFFE6B84C);
			}
			case "hug" -> {
				emo.applyDelta(EmotionType.AFFECTION, 0.24f, "cutscene_hug");
				emo.applyDelta(EmotionType.LONELINESS, -0.32f, "cutscene_hug");
				emo.applyDelta(EmotionType.SADNESS, -0.22f, "cutscene_hug");
				emo.applyDelta(EmotionType.ANXIETY, -0.16f, "cutscene_hug");
				yield new FeedbackSummary("feedback.soulmate.hug", 0xFFE88FB4);
			}
			case "high_five" -> {
				emo.applyDelta(EmotionType.JOY, 0.20f, "cutscene_high_five");
				emo.applyDelta(EmotionType.PLAYFULNESS, 0.20f, "cutscene_high_five");
				emo.applyDelta(EmotionType.PRIDE, 0.10f, "cutscene_high_five");
				yield new FeedbackSummary("feedback.soulmate.high_five", 0xFFE6B84C);
			}
			case "give_gift" -> {
				emo.applyDelta(EmotionType.GRATITUDE, 0.26f, "cutscene_give_gift");
				emo.applyDelta(EmotionType.JOY, 0.20f, "cutscene_give_gift");
				emo.applyDelta(EmotionType.OFFENDED, -0.18f, "cutscene_give_gift");
				yield new FeedbackSummary("feedback.soulmate.give_gift", 0xFF57C97E);
			}
			case "dance_together" -> {
				emo.applyDelta(EmotionType.JOY, 0.22f, "cutscene_dance");
				emo.applyDelta(EmotionType.PLAYFULNESS, 0.24f, "cutscene_dance");
				emo.applyDelta(EmotionType.SADNESS, -0.14f, "cutscene_dance");
				yield new FeedbackSummary("feedback.soulmate.dance_together", 0xFF55C2D6);
			}
			case "sit_by_campfire" -> {
				emo.applyDelta(EmotionType.DEPRESSION, -0.32f, "cutscene_sit_campfire");
				emo.applyDelta(EmotionType.SADNESS, -0.20f, "cutscene_sit_campfire");
				emo.applyDelta(EmotionType.ANXIETY, -0.18f, "cutscene_sit_campfire");
				emo.applyDelta(EmotionType.AFFECTION, 0.14f, "cutscene_sit_campfire");
				yield new FeedbackSummary("feedback.soulmate.sit_by_campfire", 0xFFE6B84C);
			}
			case "share_meal" -> {
				emo.applyDelta(EmotionType.GRATITUDE, 0.20f, "cutscene_share_meal");
				emo.applyDelta(EmotionType.AFFECTION, 0.16f, "cutscene_share_meal");
				emo.applyDelta(EmotionType.JOY, 0.12f, "cutscene_share_meal");
				yield new FeedbackSummary("feedback.soulmate.share_meal", 0xFF57C97E);
			}
			case "cheer_up" -> {
				emo.applyDelta(EmotionType.SADNESS, -0.34f, "cutscene_cheer_up");
				emo.applyDelta(EmotionType.DEPRESSION, -0.28f, "cutscene_cheer_up");
				emo.applyDelta(EmotionType.JOY, 0.20f, "cutscene_cheer_up");
				yield new FeedbackSummary("feedback.soulmate.cheer_up", 0xFF57C97E);
			}
			case "apologize" -> {
				emo.applyDelta(EmotionType.OFFENDED, -0.50f, "cutscene_apologize");
				emo.applyDelta(EmotionType.ANGER, -0.40f, "cutscene_apologize");
				emo.applyDelta(EmotionType.GRATITUDE, 0.16f, "cutscene_apologize");
				yield new FeedbackSummary("feedback.soulmate.apologize", 0xFF55C2D6);
			}
			default -> new FeedbackSummary("feedback.soulmate.pet_head", 0xFFE6B84C);
		};
	}

	private static ParticleOptions particleFor(Identifier id) {
		return switch (id.getPath()) {
			case "hug", "pet_head", "pinch_cheek", "give_gift", "share_meal" -> ParticleTypes.HEART;
			case "dance_together" -> ParticleTypes.NOTE;
			case "sit_by_campfire" -> ParticleTypes.FLAME;
			default -> ParticleTypes.HAPPY_VILLAGER;
		};
	}

	private static VoiceEvent voiceFor(Identifier id) {
		return switch (id.getPath()) {
			case "high_five", "dance_together" -> VoiceEvent.TASK_DONE;
			case "apologize", "cheer_up", "pat_shoulder" -> VoiceEvent.AGREE;
			default -> VoiceEvent.GREETING;
		};
	}

	private static boolean isOnCooldown(UUID companionUuid, Identifier id, long now, int cdTicks) {
		Map<Identifier, Long> map = COOLDOWNS.get(companionUuid);
		if (map == null) {
			return false;
		}
		Long prev = map.get(id);
		return prev != null && now - prev < cdTicks;
	}

	private static void markCooldown(UUID companionUuid, Identifier id, long now) {
		COOLDOWNS.computeIfAbsent(companionUuid, k -> new ConcurrentHashMap<>()).put(id, now);
	}
}
