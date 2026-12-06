package com.soulmate.core;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.leaf.FollowOwnerNode;
import com.soulmate.ai.bt.leaf.IdleLookAroundNode;
import com.soulmate.ai.sensor.OwnerSensor;
import com.soulmate.api.SoulMateAddon;
import com.soulmate.api.SoulMateRegistries;
import com.soulmate.api.bt.BehaviorBranch;

/**
 * Built-in SoulMate addon registered through the exact same {@code soulmate_addon} Fabric entrypoint
 * as third-party addons (dogfooding).
 */
public final class SoulMateCoreAddon implements SoulMateAddon {
	public static final int PRIORITY_FOLLOW_OWNER = 400;
	public static final int PRIORITY_IDLE = 500;

	@Override
	public void register(SoulMateRegistries registries) {
		registries.registerSensor(new OwnerSensor());
		registries.registerBehaviorBranch(
				new BehaviorBranch(SoulMateMod.id("follow_owner"), PRIORITY_FOLLOW_OWNER, FollowOwnerNode::new));
		registries.registerBehaviorBranch(
				new BehaviorBranch(SoulMateMod.id("idle_look_around"), PRIORITY_IDLE, IdleLookAroundNode::new));
	}
}
