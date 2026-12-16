package com.soulmate.registry;

import com.soulmate.api.RegistryView;
import com.soulmate.api.SoulMateRegistries;
import com.soulmate.api.SoulMateRegistriesView;
import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.SkinSource;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.CompanionSensor;
import com.soulmate.api.dialogue.DialogueProvider;
import com.soulmate.api.interaction.CompanionInteractionDefinition;
import com.soulmate.api.mind.CompanionMechanic;
import com.soulmate.api.mind.MemoryConsolidator;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.ReactionRule;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.api.mind.reaction.ReactionDomain;
import com.soulmate.api.mind.reaction.ReactionRuleDefinition;
import com.soulmate.api.pathing.MovementRule;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.skill.SkillEffectType;
import com.soulmate.api.skill.SkillNodeDefinition;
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
	private final SkillEffectRegistry skillEffects = new SkillEffectRegistry();
	private final SkillRegistry skills = new SkillRegistry();
	private final DialogueProviderRegistry dialogueProviders = new DialogueProviderRegistry();
	private final LifeBranchRegistry lifeBranches = new LifeBranchRegistry();
	private final ContextualReactionRegistry environmentReactions = new ContextualReactionRegistry(ReactionDomain.ENVIRONMENT);
	private final ContextualReactionRegistry playerReactions = new ContextualReactionRegistry(ReactionDomain.PLAYER);
	private final CompanionInteractionRegistry interactions = new CompanionInteractionRegistry();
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

	@Override
	public void registerSkillEffectType(SkillEffectType effectType) {
		checkMutable("skillEffects");
		skillEffects.register(effectType);
	}

	@Override
	public void registerSkill(SkillNodeDefinition skillNode) {
		checkMutable("skills");
		skills.registerStatic(skillNode);
	}

	@Override
	public void registerDialogueProvider(DialogueProvider provider) {
		checkMutable("dialogueProviders");
		dialogueProviders.register(provider);
	}

	@Override
	public void registerLifeBranch(LifeBranchDefinition branch) {
		checkMutable("lifeBranches");
		lifeBranches.registerStatic(branch);
	}

	@Override
	public void registerEnvironmentReaction(ReactionRuleDefinition rule) {
		checkMutable("environmentReactions");
		environmentReactions.registerStatic(rule);
	}

	@Override
	public void registerPlayerReaction(ReactionRuleDefinition rule) {
		checkMutable("playerReactions");
		playerReactions.registerStatic(rule);
	}

	@Override
	public void registerInteraction(CompanionInteractionDefinition interaction) {
		checkMutable("interactions");
		interactions.register(interaction);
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

	public SkillEffectRegistry skillEffects() {
		return skillEffects;
	}

	public SkillRegistry skills() {
		return skills;
	}

	public DialogueProviderRegistry dialogueProviders() {
		return dialogueProviders;
	}

	public LifeBranchRegistry lifeBranches() {
		return lifeBranches;
	}

	public ContextualReactionRegistry environmentReactions() {
		return environmentReactions;
	}

	public ContextualReactionRegistry playerReactions() {
		return playerReactions;
	}

	public CompanionInteractionRegistry interactions() {
		return interactions;
	}

	public SoulMateRegistriesView asReadOnlyView() {
		return new SoulMateRegistriesView() {
			@Override public RegistryView<CompanionTaskDefinition> tasks() {
				return RegistryView.of(tasks::get, tasks::all);
			}
			@Override public RegistryView<CompanionRequestHandler> requests() {
				return RegistryView.of(requests::get, requests::all);
			}
			@Override public RegistryView<SkillNodeDefinition> skills() {
				return RegistryView.of(skills::get, skills::allSorted);
			}
			@Override public RegistryView<SkillEffectType> skillEffects() {
				return RegistryView.of(skillEffects::get, skillEffects::all);
			}
			@Override public RegistryView<DialogueProvider> dialogueProviders() {
				return RegistryView.of(dialogueProviders::get, dialogueProviders::allOrdered);
			}
			@Override public RegistryView<BehaviorBranch> behaviorBranches() {
				return RegistryView.of(
						id -> behaviorBranches.orderedBranches().stream().filter(b -> b.id().equals(id)).findFirst(),
						behaviorBranches::orderedBranches);
			}
			@Override public RegistryView<CompanionSensor> sensors() {
				return RegistryView.of(
						id -> sensors.all().stream().filter(s -> s.id().equals(id)).findFirst(),
						sensors::all);
			}
			@Override public RegistryView<UtilityImpulse> utilityImpulses() {
				return RegistryView.of(
						id -> utilityImpulses.all().stream().filter(u -> u.id().equals(id)).findFirst(),
						utilityImpulses::all);
			}
			@Override public RegistryView<CompanionMechanic> mechanics() {
				return RegistryView.of(
						id -> mechanics.all().stream().filter(m -> m.id().equals(id)).findFirst(),
						mechanics::all);
			}
			@Override public RegistryView<MemoryModuleType<?>> memoryModules() {
				return RegistryView.of(memoryModules::get, memoryModules::all);
			}
			@Override public RegistryView<GenderProfile> genderProfiles() {
				return RegistryView.of(genderProfiles::get, genderProfiles::all);
			}
			@Override public RegistryView<VoicePack> voicePacks() {
				return RegistryView.of(voicePacks::get, voicePacks::all);
			}
			@Override public RegistryView<SkinSource> skinSources() {
				return RegistryView.of(skinSources::get, skinSources::all);
			}
			@Override public RegistryView<LifeBranchDefinition> lifeBranches() {
				return RegistryView.of(lifeBranches::get, lifeBranches::allOrdered);
			}
			@Override public RegistryView<ReactionRuleDefinition> environmentReactions() {
				return RegistryView.of(environmentReactions::get, environmentReactions::allOrdered);
			}
			@Override public RegistryView<ReactionRuleDefinition> playerReactions() {
				return RegistryView.of(playerReactions::get, playerReactions::allOrdered);
			}
			@Override public RegistryView<CompanionInteractionDefinition> interactions() {
				return RegistryView.of(interactions::get, interactions::allOrdered);
			}
		};
	}
}
