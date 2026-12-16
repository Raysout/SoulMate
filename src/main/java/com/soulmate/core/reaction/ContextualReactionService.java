package com.soulmate.core.reaction;

import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.ai.mind.reaction.ReactionArbiter;
import com.soulmate.ai.mind.reaction.ReactionHistoryMemory;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.api.mind.reaction.ReactionDomain;
import com.soulmate.api.mind.reaction.ReactionRuleDefinition;
import com.soulmate.api.mind.reaction.TriggeredReaction;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.network.CompanionReactionS2CPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Server-side orchestrator for Stage 14 Environment (107+) and Player-Action (76+) reactions:
 * samples periodic world cues, receives Fabric player-action hooks, arbitrates via {@link ReactionArbiter},
 * applies gestures/emotions/voice, and dispatches {@link CompanionReactionS2CPayload} for 3D thought bubbles.
 */
public final class ContextualReactionService {
	private static final double PLAYER_REACTION_RANGE_SQ = 20.0 * 20.0;

	private ContextualReactionService() {
	}

	/**
	 * Lightweight periodic environment sensor called from {@code CompanionBrain} every ~60 ticks.
	 */
	public static void sampleEnvironment(ServerLevel level, CompanionEntity companion, ServerPlayer owner, long gameTime) {
		if (level == null || companion == null || !companion.isAlive()) {
			return;
		}
		var cfg = SoulMateConfig.current().reactions();
		if (!cfg.environmentReactionsEnabled()) {
			return;
		}
		BlockPos pos = companion.blockPosition();
		String trigger = detectEnvironmentTrigger(level, companion, pos);
		if (trigger != null) {
			fireTrigger(level, companion, owner, ReactionDomain.ENVIRONMENT, trigger, gameTime);
		}
	}

	public static void onOwnerBrokeBlock(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
		if (level == null || player == null || state == null) {
			return;
		}
		String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		String trigger = null;
		if (path.contains("diamond_ore") || path.contains("emerald_ore")) {
			trigger = "plr/work/mined_diamond";
		} else if (path.contains("iron_ore") || path.contains("gold_ore")) {
			trigger = "plr/work/mined_iron_gold";
		} else if (state.is(BlockTags.LOGS)) {
			trigger = "plr/work/chopped_tree";
		} else if (state.getBlock() instanceof CropBlock || state.is(BlockTags.CROPS)) {
			trigger = "plr/work/harvested_crops";
		}
		if (trigger != null) {
			fireForOwner(level, player, trigger);
		}
	}

	public static void onOwnerKilledMob(ServerLevel level, ServerPlayer player, boolean isBoss) {
		fireForOwner(level, player, isBoss ? "plr/combat/owner_kill_boss" : "plr/combat/owner_kill_mob");
	}

	public static void onOwnerDied(ServerLevel level, ServerPlayer player) {
		fireForOwner(level, player, "plr/combat/owner_died");
	}

	public static void onOwnerSlept(ServerLevel level, ServerPlayer player) {
		fireForOwner(level, player, "plr/state/owner_woke_up");
	}

	public static void onOwnerCrouchGreeted(ServerLevel level, CompanionEntity companion, ServerPlayer owner, long gameTime) {
		fireTrigger(level, companion, owner, ReactionDomain.PLAYER, "plr/move/peace_crouch", gameTime);
	}

	public static void onOwnerAteFood(ServerLevel level, CompanionEntity companion, ServerPlayer owner, long gameTime) {
		fireTrigger(level, companion, owner, ReactionDomain.PLAYER, "plr/social/owner_eating", gameTime);
	}

	public static void fireForOwner(ServerLevel level, ServerPlayer player, String triggerKey) {
		if (level == null || player == null || triggerKey == null) {
			return;
		}
		var server = level.getServer();
		if (server == null) {
			return;
		}
		CompanionEntity companion = WorldCompanionManager.get(server).resolveExistingCompanion(player);
		if (companion == null || companion.level() != level || !companion.isAlive()) {
			return;
		}
		if (companion.distanceToSqr(player) > PLAYER_REACTION_RANGE_SQ) {
			return;
		}
		fireTrigger(level, companion, player, ReactionDomain.PLAYER, triggerKey, level.getGameTime());
	}

	public static Optional<TriggeredReaction> fireTrigger(
			ServerLevel level,
			CompanionEntity companion,
			ServerPlayer owner,
			ReactionDomain domain,
			String triggerKey,
			long gameTime) {
		var reg = domain == ReactionDomain.ENVIRONMENT
				? SoulMateRegistriesImpl.instance().environmentReactions()
				: SoulMateRegistriesImpl.instance().playerReactions();
		List<ReactionRuleDefinition> candidates = reg.matchingTrigger(triggerKey);
		if (candidates.isEmpty()) {
			return Optional.empty();
		}
		ReactionHistoryMemory history = companion.brain().memoryStore().get(ReactionHistoryMemory.TYPE);
		CharacterAxes axes = companion.brain().memoryStore().peek(EmotionPersonalityMemory.TYPE)
				.map(EmotionPersonalityMemory::axes)
				.orElse(CharacterAxes.BALANCED);
		boolean inDanger = companion.brain().situation().hostileNearOwner() || companion.asView().isInImmediateDanger();

		Optional<TriggeredReaction> firedOpt = history.arbiter().tryTrigger(
				candidates, axes, inDanger, false, gameTime, SoulMateConfig.current().reactions());
		firedOpt.ifPresent(tr -> applyTriggeredReaction(level, companion, owner, tr, history.arbiter().isQuietMode()));
		return firedOpt;
	}

	private static void applyTriggeredReaction(
			ServerLevel level,
			CompanionEntity companion,
			ServerPlayer owner,
			TriggeredReaction tr,
			boolean quietMode) {
		// 1. Gesture
		Gesture gesture = parseGesture(tr.gesture());
		if (gesture != Gesture.NONE) {
			companion.asView().body().playGesture(gesture, 35);
		}
		// 2. Emotion delta
		if (!tr.emotionKey().isEmpty() && tr.emotionDelta() != 0.0f) {
			EmotionType emo = parseEmotion(tr.emotionKey());
			if (emo != null) {
				companion.brain().memoryStore().peek(EmotionPersonalityMemory.TYPE)
						.ifPresent(m -> m.applyDelta(emo, tr.emotionDelta(), tr.ruleId().getPath()));
			}
		}
		// 3. Voice (already gated by arbiter quietMode & global cooldown)
		if (!tr.voiceEvent().isEmpty()) {
			VoiceEvent ve = parseVoice(tr.voiceEvent());
			if (ve != null) {
				companion.asView().social().playVoice(ve);
			}
		}
		// 4. Visual / Thought delivery
		String delivery = SoulMateConfig.current().reactions().reactionThoughtDelivery();
		if ("off".equalsIgnoreCase(delivery)) {
			return;
		}
		if (quietMode && "chat".equalsIgnoreCase(delivery)) {
			delivery = "overhead";
		}
		CompanionReactionS2CPayload payload = new CompanionReactionS2CPayload(
				SoulMateNetworking.PROTOCOL_VERSION,
				companion.getId(),
				tr.ruleId(),
				tr.domain().serializedName(),
				tr.thoughtKey(),
				delivery);

		Set<ServerPlayer> recipients = new HashSet<>(PlayerLookup.tracking(companion));
		if (owner != null && !owner.isRemoved()) {
			recipients.add(owner);
		}
		for (ServerPlayer recipient : recipients) {
			if (ServerPlayNetworking.canSend(recipient, CompanionReactionS2CPayload.TYPE)) {
				ServerPlayNetworking.send(recipient, payload);
			}
		}
		if ("chat".equalsIgnoreCase(delivery) && owner != null && !owner.isRemoved() && !quietMode) {
			owner.sendSystemMessage(Component.literal("[" + companion.profile().name() + "] ")
					.append(Component.translatable(tr.thoughtKey())));
		}
	}

	private static String detectEnvironmentTrigger(ServerLevel level, CompanionEntity companion, BlockPos pos) {
		// Priority 1: Dimension & weather cues
		if (level.dimension() == Level.NETHER) {
			return "env/biome/nether_enter";
		}
		if (level.dimension() == Level.END) {
			return "env/biome/end_enter";
		}
		if (level.isThundering() && level.canSeeSky(pos.above())) {
			return "env/weather/thunder_start";
		}
		if (level.isRaining() && level.canSeeSky(pos.above())) {
			return "env/weather/rain_start";
		}
		// Priority 2: Cozy / notable blocks within 4 blocks
		BlockPos.MutableBlockPos cur = new BlockPos.MutableBlockPos();
		for (int dx = -3; dx <= 3; dx++) {
			for (int dy = -1; dy <= 2; dy++) {
				for (int dz = -3; dz <= 3; dz++) {
					cur.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
					BlockState st = level.getBlockState(cur);
					if (st.is(Blocks.CAMPFIRE) || st.is(Blocks.SOUL_CAMPFIRE)) {
						return "env/block/campfire_warm";
					}
					if (st.is(Blocks.JUKEBOX)) {
						return "env/block/jukebox_dance";
					}
					if (st.is(Blocks.ENCHANTING_TABLE)) {
						return "env/block/enchanting_table";
					}
					if (st.is(Blocks.DIAMOND_ORE) || st.is(Blocks.DEEPSLATE_DIAMOND_ORE)) {
						return "env/hazard/diamond_ore_spotted";
					}
					if (st.is(Blocks.LAVA)) {
						return "env/hazard/lava_nearby";
					}
				}
			}
		}
		// Priority 3: Time of day cues (uses true MC 26.3 world clock, honoring /time set & sleep)
		if (!level.dimensionType().hasFixedTime()) {
			long dayTime = Math.floorMod(level.getOverworldClockTime(), 24000L);
			if (dayTime >= 23200L || dayTime <= 800L) {
				return "env/weather/sunrise";
			}
			if (dayTime >= 11800L && dayTime <= 13100L) {
				return "env/weather/sunset";
			}
			if (dayTime >= 13500L && dayTime <= 22500L && level.canSeeSky(pos.above())) {
				return "env/weather/starry_sky";
			}
		}
		// Priority 4: Biome cue
		String biomePath = level.getBiome(pos).unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		if (biomePath.contains("cherry")) {
			return "env/biome/cherry_grove";
		}
		if (biomePath.contains("lush_caves")) {
			return "env/biome/lush_caves";
		}
		if (biomePath.contains("deep_dark")) {
			return "env/biome/deep_dark";
		}
		if (biomePath.contains("desert")) {
			return "env/biome/desert_heat";
		}
		if (biomePath.contains("snow") || biomePath.contains("taiga")) {
			return "env/biome/snowy_taiga";
		}
		return null;
	}

	private static Gesture parseGesture(String raw) {
		if (raw == null || raw.isBlank()) {
			return Gesture.NONE;
		}
		try {
			return Gesture.valueOf(raw.trim().toUpperCase(Locale.ROOT));
		} catch (Exception ignored) {
			return Gesture.NONE;
		}
	}

	private static EmotionType parseEmotion(String key) {
		for (EmotionType t : EmotionType.values()) {
			if (t.key().equalsIgnoreCase(key) || t.name().equalsIgnoreCase(key)) {
				return t;
			}
		}
		return null;
	}

	private static VoiceEvent parseVoice(String raw) {
		try {
			return VoiceEvent.valueOf(raw.trim().toUpperCase(Locale.ROOT));
		} catch (Exception ignored) {
			return null;
		}
	}
}
