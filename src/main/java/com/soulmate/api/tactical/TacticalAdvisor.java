package com.soulmate.api.tactical;

import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Registry-driven situational advisor ("mini-brain" rule) evaluated when A* needs tactical help.
 * Lower {@link #priority()} values run first. Both core behaviors and third-party addons implement this interface.
 */
public interface TacticalAdvisor {
	Identifier id();

	int priority();

	Optional<TacticalPlan> advise(TacticalContext context);
}
