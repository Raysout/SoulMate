package com.soulmate.registry;

import com.soulmate.api.SoulMateRegistries;
import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.SkinSource;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.CompanionSensor;
import com.soulmate.api.mind.CompanionMechanic;
import com.soulmate.api.mind.MemoryConsolidator;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.ReactionRule;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.pathing.MovementRule;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.tactical.CompanionReflex;
import com.soulmate.api.tactical.TacticalAdvisor;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.ui.CompanionUiDataProvider;

public final class SoulMateRegistriesImpl implements SoulMateRegistries {
	private static final SoulMateRegistriesImpl INSTANCE = new SoulMateRegistriesImpl();

	private final BehaviorBranchRegistry behaviorBranches = new BehaviorBranchRegistry();
	private final SensorRegistry sensors = new SensorRegistry();
	private final GenderProfileRegistry genderProfiles = new GenderProfileRegistry();
	private final VoicePackRegistry voicePacks = new VoicePackRegistry();
	private final SkinSourceRegistry skinSources = new SkinSourceRegistry();
	private final CompanionTaskRegistry tasks = new CompanionTaskRegistry();
	private final RequestHandlerRegistry requests = new RequestHandlerRegistry();
	private final TacticalAdvisorRegistry tacticalAdvisors = new TacticalAdvisorRegistry();
	private final ReflexRegistry reflexes = new ReflexRegistry();
	private final MovementRuleRegistry movementRules = new MovementRuleRegistry();
	private final UtilityImpulseRegistry utilityImpulses = new UtilityImpulseRegistry();
	private final ReactionRuleRegistry reactionRules = new ReactionRuleRegistry();
	private final CompanionMechanicRegistry mechanics = new CompanionMechanicRegistry();
	private final MemoryModuleRegistry memoryModules = new MemoryModuleRegistry();
	private final MemoryConsolidatorRegistry memoryConsolidators = new MemoryConsolidatorRegistry();
	private final CompanionDataSectionRegistry uiDataProviders = new CompanionDataSectionRegistry();
	private volatile boolean frozen = false;

	public static SoulMateRegistriesImpl instance() {
		return INSTANCE;
	}

	public void freeze() {
		this.frozen = true;
	}

	public boolean isFrozen() {
		return frozen;
	}

	private void checkMutable(String registryName) {
		if (frozen) {
			throw new IllegalStateException(
					"SoulMate registries are frozen after addon initialization (attempted registration to " + registryName + ")");
		}
	}

	@Override
	public void registerBehaviorBranch(BehaviorBranch branch) {
		checkMutable("behaviorBranches");
		behaviorBranches.register(branch);
	}

	@Override
	public void registerSensor(CompanionSensor sensor) {
		checkMutable("sensors");
		sensors.register(sensor);
	}

	@Override
	public void registerGenderProfile(GenderProfile genderProfile) {
		checkMutable("genderProfiles");
		genderProfiles.register(genderProfile);
	}

	@Override
	public void registerVoicePack(VoicePack voicePack) {
		checkMutable("voicePacks");
		voicePacks.register(voicePack);
	}

	@Override
	public void registerSkinSource(SkinSource skinSource) {
		checkMutable("skinSources");
		skinSources.register(skinSource);
	}

	@Override
	public void registerTask(CompanionTaskDefinition taskDefinition) {
		checkMutable("tasks");
		tasks.register(taskDefinition);
	}

	@Override
	public void registerRequestHandler(CompanionRequestHandler requestHandler) {
		checkMutable("requests");
		requests.register(requestHandler);
	}

	@Override
	public void registerTacticalAdvisor(TacticalAdvisor advisor) {
		checkMutable("tacticalAdvisors");
		tacticalAdvisors.register(advisor);
	}

	@Override
	public void registerReflex(CompanionReflex reflex) {
		checkMutable("reflexes");
		reflexes.register(reflex);
	}

	@Override
	public void registerMovementRule(MovementRule rule) {
		checkMutable("movementRules");
		movementRules.register(rule);
	}

	@Override
	public void registerUtilityImpulse(UtilityImpulse impulse) {
		checkMutable("utilityImpulses");
		utilityImpulses.register(impulse);
	}

	@Override
	public void registerReactionRule(ReactionRule rule) {
		checkMutable("reactionRules");
		reactionRules.register(rule);
	}

	@Override
	public void registerMechanic(CompanionMechanic mechanic) {
		checkMutable("mechanics");
		mechanics.register(mechanic);
	}

	@Override
	public void registerMemoryModule(MemoryModuleType<?> moduleType) {
		checkMutable("memoryModules");
		memoryModules.register(moduleType);
	}

	@Override
	public void registerMemoryConsolidator(MemoryConsolidator consolidator) {
		checkMutable("memoryConsolidators");
		memoryConsolidators.register(consolidator);
	}

	@Override
	public void registerUiDataProvider(CompanionUiDataProvider provider) {
		checkMutable("uiDataProviders");
		uiDataProviders.register(provider);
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

	public RequestHandlerRegistry requests() {
		return requests;
	}

	public TacticalAdvisorRegistry tacticalAdvisors() {
		return tacticalAdvisors;
	}

	public ReflexRegistry reflexes() {
		return reflexes;
	}

	public MovementRuleRegistry movementRules() {
		return movementRules;
	}

	public UtilityImpulseRegistry utilityImpulses() {
		return utilityImpulses;
	}

	public ReactionRuleRegistry reactionRules() {
		return reactionRules;
	}

	public CompanionMechanicRegistry mechanics() {
		return mechanics;
	}

	public MemoryModuleRegistry memoryModules() {
		return memoryModules;
	}

	public MemoryConsolidatorRegistry memoryConsolidators() {
		return memoryConsolidators;
	}

	public CompanionDataSectionRegistry uiDataProviders() {
		return uiDataProviders;
	}
}
