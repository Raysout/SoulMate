package com.soulmate.core.brain;

import com.soulmate.ai.bt.RootCompanionTreeFactory;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.bt.engine.BtDebugger;
import com.soulmate.ai.mind.BrainEventBus;
import com.soulmate.ai.mind.EpisodicMemory;
import com.soulmate.ai.mind.SpatialMemory;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.CompanionMechanic;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.pathing.CompanionNavigationService;
import com.soulmate.core.world.WorldInteractionService;
import com.soulmate.core.world.WorldSituationSampler;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Unified Cognitive Companion Brain orchestrator (Brain v2):
 * coordinates Perception &amp; Memory (sensors, WorldSituation, EpisodicMemory, MindState),
 * Hybrid Deliberation (Priority Safety/Orders BT + UtilityDirector),
 * Motor/Locomotion (20 Hz 3D A* + Swimming), and Priority-Layered Gaze (Look-Before-Act).
 */
public final class CompanionBrain {
	private static final double PASSIVE_PICKUP_RADIUS = 1.5;

	private final CompanionEntity companion;
	private final CompanionNavigationService locomotion;
	private final GazeController gaze;
	private final BodyLanguageController bodyLanguage;
	private final EpisodicMemory memory = new EpisodicMemory();
	private final SpatialMemory spatialMemory = new SpatialMemory();
	private final WorldSituationSampler.SamplerCache samplerCache = new WorldSituationSampler.SamplerCache();
	private PersonalityProfile personality = PersonalityProfile.BALANCED;
	private BrainEventBus eventBus;
	private WorldSituation situation = WorldSituation.EMPTY;
	private String utilityDebugSummary = "idle";
	private SkillModifierQuery skillModifiers = SkillModifierQuery.IDENTITY;
	private BehaviorTreeRunner btRunner;
	private List<CompanionMechanic> mechanics;
	private final Map<Identifier, Long> mechanicLastTick = new HashMap<>();
	private long lastPassivePickupTick = -1L;
	private long lastRangedShotTick = Long.MIN_VALUE;

	public CompanionBrain(CompanionEntity companion) {
		this.companion = companion;
		this.locomotion = new CompanionNavigationService(companion);
		this.gaze = new GazeController(companion);
		this.bodyLanguage = new BodyLanguageController(companion);
	}

	public CompanionNavigationService locomotion() {
		return locomotion;
	}

	public GazeController gaze() {
		return gaze;
	}

	public BodyLanguageController bodyLanguage() {
		return bodyLanguage;
	}

	public EpisodicMemory memory() {
		return memory;
	}

	public SpatialMemory spatialMemory() {
		return spatialMemory;
	}

	public long lastRangedShotTick() {
		return lastRangedShotTick;
	}

	public void markRangedShotTick(long gameTime) {
		this.lastRangedShotTick = gameTime;
	}

	public WorldSituationSampler.SamplerCache samplerCache() {
		return samplerCache;
	}

	public PersonalityProfile personality() {
		return personality;
	}

	public void setPersonality(PersonalityProfile profile) {
		this.personality = profile != null ? profile : PersonalityProfile.BALANCED;
	}

	public BrainEventBus eventBus() {
		if (eventBus == null) {
			eventBus = new BrainEventBus(SoulMateRegistriesImpl.instance().reactionRules().all());
		}
		return eventBus;
	}

	public boolean publishEvent(BrainEvent event) {
		return event != null && eventBus().dispatch(companion.asView(), situation, event);
	}

	public WorldSituation situation() {
		return situation;
	}

	public void updateSituation(WorldSituation updated) {
		this.situation = Objects.requireNonNull(updated, "updated");
	}

	public void setUtilityDebugSummary(String summary) {
		this.utilityDebugSummary = summary != null ? summary : "idle";
	}

	public SkillModifierQuery skillModifiers() {
		return skillModifiers;
	}

	public void setSkillModifiers(SkillModifierQuery query) {
		this.skillModifiers = query != null ? query : SkillModifierQuery.IDENTITY;
	}

	public BehaviorTreeRunner btRunner() {
		if (btRunner == null) {
			SoulMateRegistriesImpl registries = SoulMateRegistriesImpl.instance();
			int phaseOffset = Math.abs(companion.getId());
			btRunner = new BehaviorTreeRunner(
					RootCompanionTreeFactory.create(registries.behaviorBranches()),
					registries.sensors().all(),
					phaseOffset);
		}
		return btRunner;
	}

	/**
	 * Single 20 Hz tick invoked by {@link CompanionEntity#customServerAiStep(ServerLevel)}.
	 */
	public void tick(ServerLevel level) {
		long gameTime = level.getGameTime();
		int phase = Math.abs(companion.getId());

		// 1. Touch-range passive item pickup (phase-staggered cadence across companions)
		int pickupInterval = SoulMateConfig.current().passivePickupIntervalTicks();
		if (lastPassivePickupTick < 0L
				|| (gameTime - lastPassivePickupTick >= pickupInterval && ((gameTime + phase) % pickupInterval == 0L))) {
			lastPassivePickupTick = gameTime;
			WorldInteractionService.pickupNearbyItems(companion, level, PASSIVE_PICKUP_RADIUS, true);
		}

		// 2. Deliberation layer (LOD-throttled Behavior Tree + budgeted Sensors)
		btRunner().tick(companion.asView(), gameTime);

		// 3. Motor layer (20 Hz smooth 3D A* steering, swimming & world actions)
		locomotion.tickSteering(level);
		locomotion.swimController().tickPassive(level);

		// 4. Body language & expression layer (20 Hz: emotes, owner Shift-Shift detection, contextual torch)
		ServerPlayer owner = companion.ownerUuid() != null
				? level.getServer().getPlayerList().getPlayer(companion.ownerUuid())
				: null;
		bodyLanguage.tick(level, owner, gameTime);

		// 5. Priority-layered Gaze controller (20 Hz; yields body/head pitch while horizontally diving/swimming)
		boolean moving = locomotion.isActive() || !companion.getNavigation().isDone();
		if (!locomotion.swimController().isHorizontalSwimActive()) {
			gaze.tick(moving, gameTime);
		}

		// 6. Pluggable periodic mechanics (hunger/regen, auto-armor, addon vitals)
		tickMechanics(gameTime);
	}

	private void tickMechanics(long gameTime) {
		if (mechanics == null) {
			mechanics = SoulMateRegistriesImpl.instance().mechanics().all();
		}
		int phase = Math.abs(companion.getId());
		for (int i = 0; i < mechanics.size(); i++) {
			CompanionMechanic mechanic = mechanics.get(i);
			int interval = Math.max(1, mechanic.intervalTicks());
			long last = mechanicLastTick.getOrDefault(mechanic.id(), Long.MIN_VALUE);
			if (last == Long.MIN_VALUE
					|| (gameTime - last >= interval && ((gameTime + phase + i) % interval == 0L))) {
				mechanicLastTick.put(mechanic.id(), gameTime);
				mechanic.tick(companion.asView(), gameTime);
			}
		}
	}

	public void resetOnCancel(ServerLevel level) {
		locomotion.clear();
		gaze.clearAll();
		bodyLanguage.clear();
		if (btRunner != null) {
			btRunner.stopAll(companion.asView(), level.getGameTime());
		}
	}

	public void onDeath(ServerLevel level) {
		resetOnCancel(level);
	}

	public void appendDebugLines(StringBuilder sb, long gameTime) {
		BehaviorTreeRunner runner = btRunner();
		BtDebugger dbg = runner.debugger();
		sb.append("  Active Task: ").append(companion.taskQueue().activeTask()
				.map(t -> t.taskId() + " " + t.params()).orElse("none"))
				.append(" | Request: ").append(companion.requestQueue().activeRequest()
						.map(r -> r.instance().requestId().toString()).orElse("none"))
				.append(" | Bag: ").append(companion.inventory().countTotalItems()).append(" item(s)\n");
		sb.append("  Active Branch: ").append(dbg.activeBranchId()).append(" (").append(dbg.activeNodeName()).append(")\n");
		sb.append("  Status: ").append(dbg.lastStatus())
				.append(" | LOD: ").append(dbg.currentLodInterval()).append("t")
				.append(" | dt: ").append(dbg.lastDeltaTicks()).append("t")
				.append(" | Gaze: ").append(gaze.debugSummary()).append('\n');
		sb.append("  AStar: ").append(locomotion.debugSummary()).append('\n');
		MindState mind = companion.mindState().snapshot();
		CompanionVitals vitals = companion.vitals().snapshot();
		sb.append("  Mind: mood=").append(String.format(Locale.ROOT, "%.2f", mind.mood()))
				.append(" trust=").append(String.format(Locale.ROOT, "%.1f", mind.trust()))
				.append(" energy=").append(String.format(Locale.ROOT, "%.2f", mind.energy()))
				.append(" food=").append(vitals.foodLevel()).append("/20")
				.append(" stance=").append(companion.stance())
				.append(" | Utility: ").append(utilityDebugSummary).append('\n');
		sb.append("  Situation: owner=").append(situation.ownerActivity())
				.append(" rain=").append(situation.raining())
				.append(" night=").append(situation.nightTime())
				.append(" light=").append(situation.blockLight())
				.append(" roof=").append(situation.underRoof())
				.append(" threat=").append(situation.hostileNearOwner())
				.append(" | Memory(").append(memory.size()).append("): ")
				.append(memory.compactSummary(3)).append('\n');
		sb.append("  Expr: ").append(bodyLanguage.expressionState())
				.append(" | Home: ").append(spatialMemory.homeAnchor().map(Object::toString).orElse("none"))
				.append(" | OwnerAfk: ").append(bodyLanguage.ownerTracker().afkTicks()).append("t (")
				.append(bodyLanguage.ownerTracker().heldCategory()).append(")\n");
		Map<Identifier, String> bb = runner.blackboard().snapshot(gameTime);
		sb.append("  Blackboard (").append(bb.size()).append("): ").append(bb);
	}

	/**
	 * Compact cognitive state summary ready for Stage 6 AI Dialogue context builders.
	 */
	public String describeStateForDialogue() {
		BtDebugger dbg = btRunner().debugger();
		MindState mind = companion.mindState().snapshot();
		String task = companion.taskQueue().activeTask().map(t -> t.taskId().toString()).orElse("none");
		String request = companion.requestQueue().activeRequest()
				.map(r -> r.instance().requestId().toString()).orElse("none");
		return "branch=" + dbg.activeBranchId() + ", utility=" + utilityDebugSummary
				+ ", task=" + task + ", request=" + request
				+ ", mood=" + String.format(Locale.ROOT, "%.2f", mind.mood())
				+ ", trust=" + String.format(Locale.ROOT, "%.1f", mind.trust())
				+ ", food=" + companion.vitals().snapshot().foodLevel() + "/20"
				+ ", stance=" + companion.stance().serializedName()
				+ ", ownerActivity=" + situation.ownerActivity()
				+ ", raining=" + situation.raining() + ", night=" + situation.nightTime()
				+ ", expr=" + bodyLanguage.expressionState().posture() + "/" + bodyLanguage.expressionState().mood()
				+ ", home=" + spatialMemory.homeAnchor().map(Object::toString).orElse("none")
				+ ", ownerAfk=" + bodyLanguage.ownerTracker().afkTicks()
				+ ", recentMemory=[" + memory.compactSummary(4) + "]"
				+ ", tactical=" + locomotion.lastTacticalNote()
				+ ", bagItems=" + companion.inventory().countTotalItems();
	}
}
