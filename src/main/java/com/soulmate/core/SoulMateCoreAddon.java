package com.soulmate.core;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.leaf.ActiveRequestBranchNode;
import com.soulmate.ai.bt.leaf.ActiveTaskBranchNode;
import com.soulmate.ai.bt.leaf.ReflexBranchNode;
import com.soulmate.ai.bt.leaf.SurvivalNode;
import com.soulmate.ai.mind.CoreReactionRules;
import com.soulmate.ai.mind.LandmarkConsolidator;
import com.soulmate.ai.mind.OwnerPreferenceMemory;
import com.soulmate.ai.mind.RelationshipMemory;
import com.soulmate.ai.mind.SemanticFactMemory;
import com.soulmate.ai.mind.SocialPreferenceConsolidator;
import com.soulmate.ai.mind.UtilityBranchNode;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.ai.mind.impulse.AmbientIdleImpulse;
import com.soulmate.ai.mind.impulse.CareForOwnerImpulse;
import com.soulmate.ai.mind.impulse.CompanionFollowImpulse;
import com.soulmate.ai.mind.impulse.CuriosityImpulse;
import com.soulmate.ai.mind.impulse.DepositToBaseChestImpulse;
import com.soulmate.ai.mind.impulse.EatWhenHungryImpulse;
import com.soulmate.ai.mind.impulse.ProtectOwnerImpulse;
import com.soulmate.ai.mind.impulse.RideVehicleWithOwnerImpulse;
import com.soulmate.ai.mind.impulse.ShelterImpulse;
import com.soulmate.ai.mind.impulse.SleepNearbyImpulse;
import com.soulmate.ai.mind.impulse.SocialGreetingImpulse;
import com.soulmate.ai.mind.impulse.StayNearAnchorImpulse;
import com.soulmate.ai.pathing.rules.DoorAndGateRule;
import com.soulmate.ai.pathing.rules.FluidAndClimbRule;
import com.soulmate.ai.pathing.rules.TerrainModifyRule;
import com.soulmate.ai.pathing.rules.VerticalParkourRule;
import com.soulmate.ai.pathing.rules.WalkAndDiagonalRule;
import com.soulmate.ai.reflex.EscapeEnclosureReflex;
import com.soulmate.ai.reflex.ExtinguishFireReflex;
import com.soulmate.ai.reflex.YieldToBuilderReflex;
import com.soulmate.ai.sensor.OwnerSensor;
import com.soulmate.ai.sensor.SituationSensor;
import com.soulmate.ai.tactical.GatherScaffoldBlocksAdvisor;
import com.soulmate.api.SoulMateAddon;
import com.soulmate.api.SoulMateRegistries;
import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.appearance.SkinSource;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.core.audio.SoulMateSounds;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.mechanics.AutoArmorMechanic;
import com.soulmate.core.mechanics.HungerMechanic;
import com.soulmate.feature.requests.AskForHelpRequest;
import com.soulmate.feature.requests.AskForItemRequest;
import com.soulmate.feature.requests.AskToGatherRequest;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.registry.SoulMateRegistriesImpl;

/**
 * Built-in SoulMate addon registered through the exact same {@code soulmate_addon} Fabric entrypoint
 * as third-party addons (dogfooding).
 */
public final class SoulMateCoreAddon implements SoulMateAddon {
	public static final int PRIORITY_REFLEX = 80;
	public static final int PRIORITY_SURVIVAL = 100;
	public static final int PRIORITY_ACTIVE_REQUEST = 200;
	public static final int PRIORITY_ACTIVE_TASK = 300;
	public static final int PRIORITY_UTILITY_AUTONOMY = 400;

	@Override
	public void register(SoulMateRegistries registries) {
		registries.registerSensor(new OwnerSensor());
		registries.registerSensor(new SituationSensor());

		registries.registerBehaviorBranch(
				new BehaviorBranch(
						SoulMateMod.id("reflex"),
						PRIORITY_REFLEX,
						() -> new ReflexBranchNode(SoulMateRegistriesImpl.instance().reflexes())));
		registries.registerBehaviorBranch(
				new BehaviorBranch(SoulMateMod.id("survival"), PRIORITY_SURVIVAL, SurvivalNode::new));
		registries.registerBehaviorBranch(
				new BehaviorBranch(SoulMateMod.id("active_request"), PRIORITY_ACTIVE_REQUEST, ActiveRequestBranchNode::new));
		registries.registerBehaviorBranch(
				new BehaviorBranch(
						SoulMateMod.id("active_task"),
						PRIORITY_ACTIVE_TASK,
						() -> new ActiveTaskBranchNode(SoulMateRegistriesImpl.instance().tasks())));
		registries.registerBehaviorBranch(
				new BehaviorBranch(
						SoulMateMod.id("utility_autonomy"),
						PRIORITY_UTILITY_AUTONOMY,
						() -> new UtilityBranchNode(SoulMateRegistriesImpl.instance().utilityImpulses())));

		// Core autonomous utility impulses (add new habits, reactions, or social behaviors here without editing the core)
		registries.registerUtilityImpulse(new ProtectOwnerImpulse());
		registries.registerUtilityImpulse(new EatWhenHungryImpulse());
		registries.registerUtilityImpulse(new SleepNearbyImpulse());
		registries.registerUtilityImpulse(new RideVehicleWithOwnerImpulse());
		registries.registerUtilityImpulse(new SocialGreetingImpulse());
		registries.registerUtilityImpulse(new CareForOwnerImpulse());
		registries.registerUtilityImpulse(new DepositToBaseChestImpulse());
		registries.registerUtilityImpulse(new ShelterImpulse());
		registries.registerUtilityImpulse(new CuriosityImpulse());
		registries.registerUtilityImpulse(new CompanionFollowImpulse());
		registries.registerUtilityImpulse(new StayNearAnchorImpulse());
		registries.registerUtilityImpulse(new AmbientIdleImpulse());

		// Core pluggable periodic mechanics (hunger/regen, auto-armor)
		registries.registerMechanic(new HungerMechanic());
		registries.registerMechanic(new AutoArmorMechanic());

		// Core pluggable memory modules & consolidators (Memory v3)
		registries.registerMemoryModule(WaypointMemory.TYPE);
		registries.registerMemoryModule(OwnerPreferenceMemory.TYPE);
		registries.registerMemoryModule(RelationshipMemory.TYPE);
		registries.registerMemoryModule(SemanticFactMemory.TYPE);
		registries.registerMemoryConsolidator(new LandmarkConsolidator());
		registries.registerMemoryConsolidator(new SocialPreferenceConsolidator());

		// Core non-interrupting micro-reaction rules
		for (var rule : CoreReactionRules.defaults()) {
			registries.registerReactionRule(rule);
		}

		// Reference orders (single source of truth for BT, UI, Skills, and AI Tool Schema)
		registries.registerTask(ChopWoodTask.definition());
		registries.registerTask(FindFoodTask.definition());
		registries.registerTask(MineBlocksTask.definition());

		// Reference soft contextual requests ("Ask" / Попросить)
		registries.registerRequestHandler(new AskForItemRequest());
		registries.registerRequestHandler(new AskForHelpRequest());
		registries.registerRequestHandler(new AskToGatherRequest());

		// Core tactical mini-brain advisors & proactive reflexes (dogfooded via SoulMateRegistries)
		registries.registerTacticalAdvisor(new GatherScaffoldBlocksAdvisor());
		registries.registerReflex(new ExtinguishFireReflex());
		registries.registerReflex(new YieldToBuilderReflex());
		registries.registerReflex(new EscapeEnclosureReflex());

		// Core 3D A* movement rules (dogfooded via SoulMateRegistries)
		registries.registerMovementRule(new WalkAndDiagonalRule());
		registries.registerMovementRule(new VerticalParkourRule());
		registries.registerMovementRule(new FluidAndClimbRule());
		registries.registerMovementRule(new DoorAndGateRule());
		registries.registerMovementRule(new TerrainModifyRule());

		registries.registerVoicePack(new VoicePack(
				ProfileComponent.VOICE_MALE_DEFAULT,
				"Male (Default)",
				ProfileComponent.GENDER_MALE,
				SoulMateSounds.MALE_VOICE_IDS,
				false));
		registries.registerVoicePack(new VoicePack(
				ProfileComponent.VOICE_FEMALE_DEFAULT,
				"Female (Default)",
				ProfileComponent.GENDER_FEMALE,
				SoulMateSounds.FEMALE_VOICE_IDS,
				false));

		registries.registerGenderProfile(new GenderProfile(
				ProfileComponent.GENDER_MALE,
				"Male",
				ProfileComponent.VOICE_MALE_DEFAULT,
				false,
				SkinModelType.WIDE));
		registries.registerGenderProfile(new GenderProfile(
				ProfileComponent.GENDER_FEMALE,
				"Female",
				ProfileComponent.VOICE_FEMALE_DEFAULT,
				true,
				SkinModelType.SLIM));

		registries.registerSkinSource(new SkinSource(ProfileComponent.SKIN_SOURCE_PRESET, "Preset", false));
		registries.registerSkinSource(new SkinSource(ProfileComponent.SKIN_SOURCE_FILE, "Local File (.png)", true));
		registries.registerSkinSource(new SkinSource(ProfileComponent.SKIN_SOURCE_PLAYER, "Player Nick", true));
	}
}
