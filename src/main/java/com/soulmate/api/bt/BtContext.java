package com.soulmate.api.bt;

import com.soulmate.api.CompanionView;

public interface BtContext {
	CompanionView companion();

	BtBlackboard blackboard();

	long gameTime();

	/**
	 * Real elapsed server game ticks since the previous BT evaluation.
	 * Nodes must use {@link #gameTime()} or {@link #deltaTicks()} instead of assuming 20 Hz ticks.
	 */
	long deltaTicks();
}
