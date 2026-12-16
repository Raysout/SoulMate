package com.soulmate.api;

import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.SkinSource;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.CompanionSensor;
import com.soulmate.api.dialogue.DialogueProvider;
import com.soulmate.api.interaction.CompanionInteractionDefinition;
import com.soulmate.api.mind.CompanionMechanic;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.api.mind.reaction.ReactionRuleDefinition;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.skill.SkillEffectType;
import com.soulmate.api.skill.SkillNodeDefinition;
import com.soulmate.api.task.CompanionTaskDefinition;

/**
 * Read-only snapshot facade over all SoulMate common registries (API v1.0).
 */
public interface SoulMateRegistriesView {
	SoulMateRegistriesView EMPTY = new SoulMateRegistriesView() {
		@Override public RegistryView<CompanionTaskDefinition> tasks() { return RegistryView.empty(); }
		@Override public RegistryView<CompanionRequestHandler> requests() { return RegistryView.empty(); }
		@Override public RegistryView<SkillNodeDefinition> skills() { return RegistryView.empty(); }
		@Override public RegistryView<SkillEffectType> skillEffects() { return RegistryView.empty(); }
		@Override public RegistryView<DialogueProvider> dialogueProviders() { return RegistryView.empty(); }
		@Override public RegistryView<BehaviorBranch> behaviorBranches() { return RegistryView.empty(); }
		@Override public RegistryView<CompanionSensor> sensors() { return RegistryView.empty(); }
		@Override public RegistryView<UtilityImpulse> utilityImpulses() { return RegistryView.empty(); }
		@Override public RegistryView<CompanionMechanic> mechanics() { return RegistryView.empty(); }
		@Override public RegistryView<MemoryModuleType<?>> memoryModules() { return RegistryView.empty(); }
		@Override public RegistryView<GenderProfile> genderProfiles() { return RegistryView.empty(); }
		@Override public RegistryView<VoicePack> voicePacks() { return RegistryView.empty(); }
		@Override public RegistryView<SkinSource> skinSources() { return RegistryView.empty(); }
	};

	RegistryView<CompanionTaskDefinition> tasks();

	RegistryView<CompanionRequestHandler> requests();

	RegistryView<SkillNodeDefinition> skills();

	RegistryView<SkillEffectType> skillEffects();

	RegistryView<DialogueProvider> dialogueProviders();

	RegistryView<BehaviorBranch> behaviorBranches();

	RegistryView<CompanionSensor> sensors();

	RegistryView<UtilityImpulse> utilityImpulses();

	RegistryView<CompanionMechanic> mechanics();

	RegistryView<MemoryModuleType<?>> memoryModules();

	RegistryView<GenderProfile> genderProfiles();

	RegistryView<VoicePack> voicePacks();

	RegistryView<SkinSource> skinSources();

	default RegistryView<LifeBranchDefinition> lifeBranches() {
		return RegistryView.empty();
	}

	default RegistryView<ReactionRuleDefinition> environmentReactions() {
		return RegistryView.empty();
	}

	default RegistryView<ReactionRuleDefinition> playerReactions() {
		return RegistryView.empty();
	}

	default RegistryView<CompanionInteractionDefinition> interactions() {
		return RegistryView.empty();
	}
}
