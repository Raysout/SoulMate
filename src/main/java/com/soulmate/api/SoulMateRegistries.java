package com.soulmate.api;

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
import com.soulmate.api.mind.reaction.ReactionRuleDefinition;
import com.soulmate.api.pathing.MovementRule;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.skill.SkillEffectType;
import com.soulmate.api.skill.SkillNodeDefinition;
import com.soulmate.api.tactical.CompanionReflex;
import com.soulmate.api.tactical.TacticalAdvisor;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.ui.CompanionUiDataProvider;

/**
 * Public registration facade used by both SoulMate's built-in modules and third-party addons.
 */
public interface SoulMateRegistries {
	void registerBehaviorBranch(BehaviorBranch branch);

	void registerSensor(CompanionSensor sensor);

	void registerGenderProfile(GenderProfile genderProfile);

	void registerVoicePack(VoicePack voicePack);

	void registerSkinSource(SkinSource skinSource);

	void registerTask(CompanionTaskDefinition taskDefinition);

	void registerRequestHandler(CompanionRequestHandler requestHandler);

	void registerTacticalAdvisor(TacticalAdvisor advisor);

	void registerReflex(CompanionReflex reflex);

	void registerMovementRule(MovementRule rule);

	void registerUtilityImpulse(UtilityImpulse impulse);

	void registerReactionRule(ReactionRule rule);

	void registerMechanic(CompanionMechanic mechanic);

	void registerMemoryModule(MemoryModuleType<?> moduleType);

	void registerMemoryConsolidator(MemoryConsolidator consolidator);

	void registerUiDataProvider(CompanionUiDataProvider provider);

	void registerSkillEffectType(SkillEffectType effectType);

	void registerSkill(SkillNodeDefinition skillNode);

	void registerDialogueProvider(DialogueProvider provider);

	default void registerLifeBranch(LifeBranchDefinition branch) {
	}

	default void registerEnvironmentReaction(ReactionRuleDefinition rule) {
	}

	default void registerPlayerReaction(ReactionRuleDefinition rule) {
	}

	default void registerInteraction(CompanionInteractionDefinition interaction) {
	}
}
