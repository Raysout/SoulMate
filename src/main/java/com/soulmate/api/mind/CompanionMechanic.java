package com.soulmate.api.mind;

import com.soulmate.api.CompanionView;
import net.minecraft.resources.Identifier;

/**
 * Pluggable periodic gameplay mechanic (e.g. hunger/regen, auto-armor, future stamina/thirst/sanity).
 * Implementations MUST remain stateless across companions (store per-companion state on components or blackboard).
 */
public interface CompanionMechanic {
	Identifier id();

	/**
	 * Minimum interval between ticks (in server game ticks, 20 ticks = 1 second).
	 */
	int intervalTicks();

	void tick(CompanionView view, long gameTime);
}
