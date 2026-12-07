package com.soulmate.ai.mind;

import com.soulmate.api.CompanionView;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.ReactionRule;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-Java non-interrupting micro-reaction dispatcher with global and per-rule anti-spam budgets.
 */
public final class BrainEventBus {
	public static final long DEFAULT_GLOBAL_COOLDOWN_TICKS = 40L;

	private final List<ReactionRule> rules;
	private final long globalCooldownTicks;
	private final Map<Identifier, Long> ruleCooldownUntil = new HashMap<>();
	private long globalCooldownUntil = Long.MIN_VALUE;

	public BrainEventBus(List<ReactionRule> rules) {
		this(rules, DEFAULT_GLOBAL_COOLDOWN_TICKS);
	}

	public BrainEventBus(List<ReactionRule> rules, long globalCooldownTicks) {
		this.rules = List.copyOf(Objects.requireNonNull(rules, "rules"));
		this.globalCooldownTicks = Math.max(0L, globalCooldownTicks);
	}

	/**
	 * Dispatches a {@link BrainEvent} to at most one eligible {@link ReactionRule} respecting anti-spam windows.
	 */
	public boolean dispatch(CompanionView view, WorldSituation situation, BrainEvent event) {
		Objects.requireNonNull(view, "view");
		Objects.requireNonNull(event, "event");
		long now = event.gameTime();
		if (globalCooldownUntil != Long.MIN_VALUE && now < globalCooldownUntil) {
			return false;
		}
		for (int i = 0; i < rules.size(); i++) {
			ReactionRule rule = rules.get(i);
			Long until = ruleCooldownUntil.get(rule.id());
			if (until != null && now < until) {
				continue;
			}
			if (!rule.matches(event, situation)) {
				continue;
			}
			rule.react(view, event);
			ruleCooldownUntil.put(rule.id(), now + Math.max(1L, rule.cooldownTicks()));
			if (globalCooldownTicks > 0L) {
				globalCooldownUntil = now + globalCooldownTicks;
			}
			return true;
		}
		return false;
	}

	public void reset() {
		ruleCooldownUntil.clear();
		globalCooldownUntil = Long.MIN_VALUE;
	}
}
