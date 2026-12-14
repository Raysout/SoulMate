package com.soulmate.core.brain;

import com.soulmate.ai.bt.RootCompanionTreeFactory;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.bt.engine.BtDebugger;
import com.soulmate.ai.mind.BrainEventBus;
import com.soulmate.ai.mind.DefaultMemoryQueryFacade;
import com.soulmate.ai.mind.EpisodicMemory;
import com.soulmate.ai.mind.LongTermMemory;
import com.soulmate.ai.mind.MemoryConsolidationPipeline;
import com.soulmate.ai.mind.MemoryStore;
import com.soulmate.ai.mind.OwnerPreferenceMemory;
import com.soulmate.ai.mind.SpatialMemory;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.CompanionMechanic;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.LongTermMemoryView;
import com.soulmate.api.mind.MemoryConsolidationContext;
import com.soulmate.api.mind.MemoryQueryFacade;
import com.soulmate.api.mind.MemoryStoreView;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.SpatialMemoryView;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.pathing.CompanionNavigationService;
import com.soulmate.core.progression.ProgressionAndHomeService;
import com.soulmate.core.reaction.ContextualReactionService;
import com.soulmate.core.skill.SkillComponent;
import com.soulmate.core.world.WorldInteractionService;
import com.soulmate.core.world.WorldSituationSampler;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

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
	private final MemoryStore memoryStore = new MemoryStore();
	private final EpisodicMemory memory = new EpisodicMemory(EpisodicMemory.DEFAULT_CAPACITY, memoryStore::onMemoryEvent);
	private final SpatialMemory spatialMemory = new SpatialMemory();
	private final LongTermMemory longTermMemory = new LongTermMemory();
	private boolean eagerModulesInitialized = false;
	private final WorldSituationSampler.SamplerCache samplerCache = new WorldSituationSampler.SamplerCache();
	private PersonalityProfile personality = PersonalityProfile.BALANCED;
	private BrainEventBus eventBus;
	private WorldSituation situation = WorldSituation.EMPTY;
	private String utilityDebugSummary = "idle";
	private SkillModifierQuery skillModifiersOverride;
	private BehaviorTreeRunner btRunner;
	private List<CompanionMechanic> mechanics;
	private final Map<Identifier, Long> mechanicLastTick = new HashMap<>();
	private long lastPassivePickupTick = -1L;
	private long lastRangedShotTick = Long.MIN_VALUE;
	private long lastMeleeAttackTick = Long.MIN_VALUE;
	private int pendingCreeperSaveEntityId = -1;
	private long pendingCreeperSaveTick = Long.MIN_VALUE;
	private long lastLongTermSampleTick = Long.MIN_VALUE;
	private long lastOwnerMealSampleTick = Long.MIN_VALUE;
	private long lastObservedOwnerMealTick = Long.MIN_VALUE;
	private long lastConsolidationTick = Long.MIN_VALUE;
	private long lastEnvReactionSampleTick = Long.MIN_VALUE;
	private final DefaultMemoryQueryFacade memoryQuery;

	public CompanionBrain(CompanionEntity companion) {
		this.companion = companion;
		this.locomotion = new CompanionNavigationService(companion);
		this.gaze = new GazeController(companion);
		this.bodyLanguage = new BodyLanguageController(companion);
		this.memoryQuery = new DefaultMemoryQueryFacade(
				memoryStore, longTermMemory, () -> companion.mindState().snapshot());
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

	public LongTermMemory longTermMemory() {
		return longTermMemory;
	}

	public MemoryStore memoryStore() {
		ensureEagerModulesInitialized();
		return memoryStore;
	}

	public MemoryQueryFacade memoryQuery() {
		ensureEagerModulesInitialized();
		return memoryQuery;
	}

	public void loadMemoryModules(Map<String, String> encoded) {
		memoryStore.loadEncoded(encoded, SoulMateRegistriesImpl.instance().memoryModules().all());
		eagerModulesInitialized = true;
	}

	private void ensureEagerModulesInitialized() {
		if (!eagerModulesInitialized) {
			eagerModulesInitialized = true;
			memoryStore.initEager(SoulMateRegistriesImpl.instance().memoryModules().all());
		}
	}

	public long lastRangedShotTick() {
		return lastRangedShotTick;
	}

	public void markRangedShotTick(long gameTime) {
		this.lastRangedShotTick = gameTime;
	}

	public long lastMeleeAttackTick() {
		return lastMeleeAttackTick;
	}

	public void markMeleeAttackTick(long gameTime) {
		this.lastMeleeAttackTick = gameTime;
	}

	public void trackPendingCreeperEncounter(int creeperEntityId, long gameTime) {
		if (this.pendingCreeperSaveEntityId != creeperEntityId) {
			this.pendingCreeperSaveEntityId = creeperEntityId;
			this.pendingCreeperSaveTick = gameTime;
		}
	}

	public void resolvePendingCreeperEncounter(ServerLevel level, net.minecraft.server.level.ServerPlayer owner, long gameTime) {
		if (pendingCreeperSaveEntityId < 0) {
			return;
		}
		net.minecraft.world.entity.Entity creeper = level.getEntity(pendingCreeperSaveEntityId);
		boolean resolved = creeper == null || !creeper.isAlive() || (gameTime - pendingCreeperSaveTick >= 100L);
		if (!resolved) {
			return;
		}
		pendingCreeperSaveEntityId = -1;
		pendingCreeperSaveTick = Long.MIN_VALUE;
		if (owner != null && owner.isAlive() && companion.isAlive()) {
			longTermMemory.recordOwnerRescue(gameTime, "creeper_save");
			driftPersonality(0.0f, 0.005f, 0.0f, 0.0f, 0.01f);
		}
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

	public void driftPersonality(
			float dCuriosity, float dBravery, float dSociability, float dPlayfulness, float dCarefulness) {
		this.personality = this.personality.drift(dCuriosity, dBravery, dSociability, dPlayfulness, dCarefulness);
	}

	public BrainEventBus eventBus() {
		if (eventBus == null) {
			eventBus = new BrainEventBus(SoulMateRegistriesImpl.instance().reactionRules().all());
		}
		return eventBus;
	}

	public boolean publishEvent(BrainEvent event) {
		if (event == null) {
			return false;
		}
		memoryStore.onBrainEvent(event, situation);
		return eventBus().dispatch(companion.asView(), situation, event);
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
		if (skillModifiersOverride != null) {
			return skillModifiersOverride;
		}
		return memoryStore.get(SkillComponent.TYPE).modifiers();
	}

	public void setSkillModifiers(SkillModifierQuery query) {
		this.skillModifiersOverride = query;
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
		String dimId = level.dimension().identifier().toString();
		spatialMemory.setActiveDimension(dimId);
		ensureEagerModulesInitialized();
		memoryStore.onDimensionChanged(dimId);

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

		// 4a. Frequent 10-tick owner meal sampling (35t debounce) so 32-tick vanilla meals aren't missed
		if (owner != null && owner.level() == level
				&& (lastOwnerMealSampleTick == Long.MIN_VALUE || gameTime - lastOwnerMealSampleTick >= 10L)) {
			lastOwnerMealSampleTick = gameTime;
			if (owner.isUsingItem() && (lastObservedOwnerMealTick == Long.MIN_VALUE
					|| gameTime - lastObservedOwnerMealTick >= 35L)) {
				ItemStack used = owner.getUseItem();
				if (ItemPolicy.isEdible(used)) {
					String foodId = BuiltInRegistries.ITEM.getKey(used.getItem()).toString();
					lastObservedOwnerMealTick = gameTime;
					longTermMemory.observeFavoredFood(foodId);
					memoryStore.get(OwnerPreferenceMemory.TYPE).observeOwnerMeal(foodId);
					ContextualReactionService.onOwnerAteFood(level, companion, owner, gameTime);
				}
			}
		}

		// 4b. Lightweight periodic LongTermMemory & DangerZone readiness sync (every 100 ticks)
		if (lastLongTermSampleTick == Long.MIN_VALUE || gameTime - lastLongTermSampleTick >= 100L) {
			lastLongTermSampleTick = gameTime;
			longTermMemory.observeDayCount(level.getServer().overworld().getGameTime() / 24000L, gameTime);
			// Refresh active danger zones into 3D A* dynamic path penalties so companion avoids recent death/ambush spots
			BlockPos3i myPos = new BlockPos3i(companion.getBlockX(), companion.getBlockY(), companion.getBlockZ());
			var activeZones = spatialMemory.activeDangerZones(gameTime);
			for (int i = 0; i < activeZones.size(); i++) {
				var zone = activeZones.get(i);
				double dx = zone.pos().x() - myPos.x();
				double dz = zone.pos().z() - myPos.z();
				if (dx * dx + dz * dz <= 32.0 * 32.0) {
					locomotion.failureHeatmap().recordFailure(
							zone.pos().x(), zone.pos().y(), zone.pos().z(),
							Math.min(18.0, 6.0 * zone.severity()), 120L, gameTime);
				}
			}
		}

		// 4c. Periodic memory consolidation pipeline + Home Attachment v2 scan + gentle mood baseline drift (every 200 ticks, phase-staggered)
		if (lastConsolidationTick == Long.MIN_VALUE
				|| (gameTime - lastConsolidationTick >= 200L && ((gameTime + phase) % 200L == 0L))) {
			lastConsolidationTick = gameTime;
			companion.mindState().driftMoodTowardBaseline(0.015f);
			if (owner != null && owner.level() == level) {
				ProgressionAndHomeService.evaluateHomeAround(level, companion, owner.blockPosition());
			} else {
				ProgressionAndHomeService.evaluateHomeAround(level, companion, companion.blockPosition());
			}
			consolidateMemories(level, MemoryConsolidationContext.Reason.PERIODIC);
		}

		// 4d. Stage 14 periodic environment reaction sensor (every 60 ticks, phase-staggered)
		if (lastEnvReactionSampleTick == Long.MIN_VALUE
				|| (gameTime - lastEnvReactionSampleTick >= 60L && ((gameTime + phase) % 60L == 0L))) {
			lastEnvReactionSampleTick = gameTime;
			ContextualReactionService.sampleEnvironment(level, companion, owner, gameTime);
		}

		// 5. Priority-layered Gaze controller (20 Hz; yields body/head pitch while horizontally diving/swimming)
		boolean moving = locomotion.isActive() || !companion.getNavigation().isDone();
		if (!locomotion.swimController().isHorizontalSwimActive()) {
			gaze.tick(moving, gameTime);
		}

		// 6. Pluggable periodic mechanics (hunger/regen, auto-armor, addon vitals)
		tickMechanics(gameTime);

		// 7. Resolve any pending creeper encounter milestone once the creeper dies/detonates and owner survived
		if (pendingCreeperSaveEntityId >= 0) {
			net.minecraft.server.level.ServerPlayer creeperOwner = companion.ownerUuid() != null
					? level.getServer().getPlayerList().getPlayer(companion.ownerUuid())
					: null;
			resolvePendingCreeperEncounter(level, creeperOwner, gameTime);
		}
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

	public void consolidateMemories(ServerLevel level, MemoryConsolidationContext.Reason reason) {
		ensureEagerModulesInitialized();
		long now = level.getGameTime();
		String dim = level.dimension().identifier().toString();
		MemoryConsolidationContext ctx = new MemoryConsolidationContext() {
			@Override public Reason reason() { return reason; }
			@Override public long gameTime() { return now; }
			@Override public String dimensionId() { return dim; }
			@Override public MemoryStoreView memories() { return memoryStore; }
			@Override public EpisodicMemoryView episodic() { return memory; }
			@Override public SpatialMemoryView spatial() { return spatialMemory; }
			@Override public LongTermMemoryView longTerm() { return longTermMemory; }
			@Override public MindState mindState() { return companion.mindState().snapshot(); }
			@Override public PersonalityProfile personality() { return personality; }
			@Override public WorldSituation situation() { return situation; }
		};
		MemoryConsolidationPipeline.run(
				memoryStore,
				SoulMateRegistriesImpl.instance().memoryConsolidators().all(),
				ctx);
	}

	public void onDeath(ServerLevel level) {
		consolidateMemories(level, MemoryConsolidationContext.Reason.COMPANION_DIED);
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
				.append(" | Dim: ").append(spatialMemory.activeDimension())
				.append(" | Home: ").append(spatialMemory.homeAnchor().map(Object::toString).orElse("none"))
				.append(" | Chests: ").append(spatialMemory.rememberedChests().size())
				.append(" | Dangers: ").append(spatialMemory.activeDangerZones(gameTime).size())
				.append(" | OwnerAfk: ").append(bodyLanguage.ownerTracker().afkTicks()).append("t (")
				.append(bodyLanguage.ownerTracker().heldCategory()).append(")\n");
		sb.append("  LongTerm: ").append(longTermMemory.compactSummary(4)).append('\n');
		String modulesSummary = memoryStore.compactSummary();
		if (!modulesSummary.isBlank()) {
			sb.append("  Modules: ").append(modulesSummary).append('\n');
		}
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
		String modulesSummary = memoryStore.compactSummary();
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
				+ ", dim=" + spatialMemory.activeDimension()
				+ ", chests=" + spatialMemory.rememberedChests().size()
				+ ", longTerm={" + longTermMemory.compactSummary(3) + "}"
				+ (modulesSummary.isBlank() ? "" : ", modules=[" + modulesSummary + "]")
				+ ", ownerAfk=" + bodyLanguage.ownerTracker().afkTicks()
				+ ", recentMemory=[" + memory.compactSummary(4) + "]"
				+ ", tactical=" + locomotion.lastTacticalNote()
				+ ", bagItems=" + companion.inventory().countTotalItems();
	}
}
