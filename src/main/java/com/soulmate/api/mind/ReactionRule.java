package com.soulmate.api.mind;

import com.soulmate.api.CompanionView;
import net.minecraft.resources.Identifier;

/**
 * Pluggable lightweight micro-reaction triggered by {@code BrainEventBus} without interrupting active tasks.
 * Ideal for quick glances, gestures, mood nudges, or future localized remarks with built-in anti-spam pacing.
 */
public interface ReactionRule {
	Identifier id();

	default long cooldownTicks() {
		return 120L;
	}

	boolean matches(BrainEvent event, WorldSituation situation);

	void react(CompanionView view, BrainEvent event);
}
