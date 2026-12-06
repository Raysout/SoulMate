package com.soulmate.api.tactical;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtNode;
import net.minecraft.resources.Identifier;

/**
 * Proactive instinct/reflex registered in {@code SoulMateRegistries.registerReflex(...)}.
 * Evaluated by {@code ReflexBranchNode} above normal tasks so the companion reacts naturally to
 * immediate situations (catching fire, standing in the owner's build spot, getting boxed in).
 */
public interface CompanionReflex {
	Identifier id();

	/**
	 * Lower values take higher precedence (e.g., 10 = fire extinguish, 40 = yield to builder, 60 = escape box).
	 */
	default int priority() {
		return 100;
	}

	boolean shouldTrigger(CompanionView view, long gameTime);

	BtNode createAction(CompanionView view, long gameTime);
}
