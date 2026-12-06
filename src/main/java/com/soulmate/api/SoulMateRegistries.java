package com.soulmate.api;

import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.CompanionSensor;

/**
 * Public registration facade used by both SoulMate's built-in modules and third-party addons.
 */
public interface SoulMateRegistries {
	void registerBehaviorBranch(BehaviorBranch branch);

	void registerSensor(CompanionSensor sensor);
}
