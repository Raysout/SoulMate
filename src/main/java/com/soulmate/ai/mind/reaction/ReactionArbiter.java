package com.soulmate.ai.mind.reaction;

import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.reaction.ReactionDomain;
import com.soulmate.api.mind.reaction.ReactionRuleDefinition;
import com.soulmate.api.mind.reaction.TriggeredReaction;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * 3-tier anti-spam Reaction Arbiter:
 * enforces per-rule, per-category, and global visual/voice/thought cooldowns,
 * suppresses ambient reactions during combat/danger/cutscenes, respects quiet mode,
 * filters by character axes, and retains the last 12 triggered reactions for the Journal UI.
 */
public final class ReactionArbiter {
	public static final int RECENT_CAPACITY = 12;
	private static final long CATEGORY_COOLDOWN_TICKS = 180L;

	private final Map<Identifier, Long> lastRuleTick = new HashMap<>();
	private final Map<String, Long> lastCategoryTick = new HashMap<>();
	private final Deque<TriggeredReaction> recent = new ArrayDeque<>(RECENT_CAPACITY);
	private final Random rng = new Random();
	private long lastGlobalVisualTick = Long.MIN_VALUE;
	private long lastGlobalVoiceTick = Long.MIN_VALUE;
	private boolean quietMode = false;

	public boolean isQuietMode() {
		return quietMode;
	}

	public void setQuietMode(boolean quietMode) {
		this.quietMode = quietMode;
	}

	public List<TriggeredReaction> recentReactions() {
		return List.copyOf(recent);
	}

	public boolean canPlayVoice(long gameTime, SoulMateConfig.ReactionsConfig cfg) {
		if (quietMode) {
			return false;
		}
		if (lastGlobalVoiceTick == Long.MIN_VALUE) {
			return true;
		}
		return gameTime - lastGlobalVoiceTick >= cfg.reactionGlobalVoiceCooldownTicks();
	}

	public void markVoicePlayed(long gameTime) {
		this.lastGlobalVoiceTick = gameTime;
	}

	public Optional<TriggeredReaction> tryTrigger(
			List<ReactionRuleDefinition> candidates,
			CharacterAxes axes,
			boolean inCombatOrDanger,
			boolean inCutscene,
			long gameTime,
			SoulMateConfig.ReactionsConfig cfg) {
		if (candidates == null || candidates.isEmpty() || inCutscene) {
			return Optional.empty();
		}
		if (cfg.reactionFrequencyMultiplier() <= 0.0) {
			return Optional.empty();
		}
		for (ReactionRuleDefinition rule : candidates) {
			if (rule.domain() == ReactionDomain.ENVIRONMENT && !cfg.environmentReactionsEnabled()) {
				continue;
			}
			if (rule.domain() == ReactionDomain.PLAYER && !cfg.playerReactionsEnabled()) {
				continue;
			}
			boolean isCritical = rule.priority() >= 90;
			if (inCombatOrDanger && !isCritical) {
				continue;
			}
			// Tier 1: Global visual/thought cooldown (critical T1 rules can break through)
			if (!isCritical && lastGlobalVisualTick != Long.MIN_VALUE
					&& gameTime - lastGlobalVisualTick < cfg.reactionGlobalVisualCooldownTicks()) {
				continue;
			}
			// Tier 2: Category cooldown
			Long prevCat = lastCategoryTick.get(rule.category());
			long catCd = isCritical ? 60L : CATEGORY_COOLDOWN_TICKS;
			if (prevCat != null && gameTime - prevCat < catCd) {
				continue;
			}
			// Tier 3: Per-rule cooldown
			Long prevRule = lastRuleTick.get(rule.id());
			if (prevRule != null && gameTime - prevRule < rule.cooldownTicks()) {
				continue;
			}
			// Character axis gating
			if (!matchesAxis(rule, axes)) {
				continue;
			}
			double effectiveChance = Math.clamp(rule.chance() * cfg.reactionFrequencyMultiplier(), 0.0, 1.0);
			if (effectiveChance < 1.0 && rng.nextDouble() > effectiveChance) {
				continue;
			}

			lastRuleTick.put(rule.id(), gameTime);
			lastCategoryTick.put(rule.category(), gameTime);
			lastGlobalVisualTick = gameTime;

			String voiceToPlay = (!quietMode && !rule.voiceEvent().isEmpty() && canPlayVoice(gameTime, cfg))
					? rule.voiceEvent()
					: "";
			if (!voiceToPlay.isEmpty()) {
				markVoicePlayed(gameTime);
			}

			TriggeredReaction triggered = new TriggeredReaction(
					rule.id(),
					rule.domain(),
					rule.category(),
					rule.thoughtKey(),
					rule.gesture(),
					voiceToPlay,
					rule.emotionKey(),
					rule.emotionDelta(),
					gameTime);
			recordRecent(triggered);
			return Optional.of(triggered);
		}
		return Optional.empty();
	}

	private void recordRecent(TriggeredReaction tr) {
		recent.addFirst(tr);
		while (recent.size() > RECENT_CAPACITY) {
			recent.removeLast();
		}
	}

	private static boolean matchesAxis(ReactionRuleDefinition rule, CharacterAxes axes) {
		if (axes == null || rule.requiredAxis().isEmpty()) {
			return true;
		}
		float val = switch (rule.requiredAxis().toLowerCase()) {
			case "kindness" -> axes.kindness();
			case "courage" -> axes.courage();
			case "sociability" -> axes.sociability();
			case "diligence" -> axes.diligence();
			default -> 0.0f;
		};
		return val >= rule.minAxisValue();
	}

	public List<String> recentThoughtKeys() {
		List<String> keys = new ArrayList<>(recent.size());
		for (TriggeredReaction t : recent) {
			keys.add(t.thoughtKey());
		}
		return keys;
	}
}
