package com.soulmate.registry;

import com.soulmate.api.SoulMateRegistries;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.CompanionSensor;

public final class SoulMateRegistriesImpl implements SoulMateRegistries {
	private static final SoulMateRegistriesImpl INSTANCE = new SoulMateRegistriesImpl();

	private final BehaviorBranchRegistry behaviorBranches = new BehaviorBranchRegistry();
	private final SensorRegistry sensors = new SensorRegistry();

	public static SoulMateRegistriesImpl instance() {
		return INSTANCE;
	}

	@Override
	public void registerBehaviorBranch(BehaviorBranch branch) {
		behaviorBranches.register(branch);
	}

	@Override
	public void registerSensor(CompanionSensor sensor) {
		sensors.register(sensor);
	}

	public BehaviorBranchRegistry behaviorBranches() {
		return behaviorBranches;
	}

	public SensorRegistry sensors() {
		return sensors;
	}
}
