package com.soulmate.registry;

import com.soulmate.api.SoulMateRegistries;
import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.SkinSource;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.CompanionSensor;
import com.soulmate.api.task.CompanionTaskDefinition;

public final class SoulMateRegistriesImpl implements SoulMateRegistries {
	private static final SoulMateRegistriesImpl INSTANCE = new SoulMateRegistriesImpl();

	private final BehaviorBranchRegistry behaviorBranches = new BehaviorBranchRegistry();
	private final SensorRegistry sensors = new SensorRegistry();
	private final GenderProfileRegistry genderProfiles = new GenderProfileRegistry();
	private final VoicePackRegistry voicePacks = new VoicePackRegistry();
	private final SkinSourceRegistry skinSources = new SkinSourceRegistry();
	private final CompanionTaskRegistry tasks = new CompanionTaskRegistry();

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

	@Override
	public void registerGenderProfile(GenderProfile genderProfile) {
		genderProfiles.register(genderProfile);
	}

	@Override
	public void registerVoicePack(VoicePack voicePack) {
		voicePacks.register(voicePack);
	}

	@Override
	public void registerSkinSource(SkinSource skinSource) {
		skinSources.register(skinSource);
	}

	@Override
	public void registerTask(CompanionTaskDefinition taskDefinition) {
		tasks.register(taskDefinition);
	}

	public BehaviorBranchRegistry behaviorBranches() {
		return behaviorBranches;
	}

	public SensorRegistry sensors() {
		return sensors;
	}

	public GenderProfileRegistry genderProfiles() {
		return genderProfiles;
	}

	public VoicePackRegistry voicePacks() {
		return voicePacks;
	}

	public SkinSourceRegistry skinSources() {
		return skinSources;
	}

	public CompanionTaskRegistry tasks() {
		return tasks;
	}
}
