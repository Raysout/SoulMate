package com.soulmate.core.brain;

import com.soulmate.ai.bt.RootCompanionTreeFactory;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.bt.engine.BtDebugger;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.pathing.CompanionNavigationService;
import com.soulmate.core.world.WorldInteractionService;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;

/**
 * Unified 4-layer Companion Brain orchestrator:
 * coordinates Perception (sensors + touch pickup), Deliberation (LOD Behavior Tree),
 * Motor/Locomotion (20 Hz 3D A*), and Priority-Layered Gaze from a single entry point.
 */
public final class CompanionBrain {
	private static final int PASSIVE_PICKUP_INTERVAL_TICKS = 4;
	private static final double PASSIVE_PICKUP_RADIUS = 1.5;

	private final CompanionEntity companion;
	private final CompanionNavigationService locomotion;
	private final GazeController gaze;
	private SkillModifierQuery skillModifiers = SkillModifierQuery.IDENTITY;
	private BehaviorTreeRunner btRunner;
	private long lastPassivePickupTick = -1L;

	public CompanionBrain(CompanionEntity companion) {
		this.companion = companion;
		this.locomotion = new CompanionNavigationService(companion);
		this.gaze = new GazeController(companion);
	}

	public CompanionNavigationService locomotion() {
		return locomotion;
	}

	public GazeController gaze() {
		return gaze;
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
			btRunner = new BehaviorTreeRunner(
					RootCompanionTreeFactory.create(registries.behaviorBranches()),
					registries.sensors().all());
		}
		return btRunner;
	}

	/**
	 * Single 20 Hz tick invoked by {@link CompanionEntity#customServerAiStep(ServerLevel)}.
	 */
	public void tick(ServerLevel level) {
		long gameTime = level.getGameTime();

		// 1. Touch-range passive item pickup (4-tick cadence)
		if (lastPassivePickupTick < 0L || gameTime - lastPassivePickupTick >= PASSIVE_PICKUP_INTERVAL_TICKS) {
			lastPassivePickupTick = gameTime;
			WorldInteractionService.pickupNearbyItems(companion, level, PASSIVE_PICKUP_RADIUS, true);
		}

		// 2. Deliberation layer (LOD-throttled Behavior Tree + budgeted Sensors)
		btRunner().tick(companion.asView(), gameTime);

		// 3. Motor layer (20 Hz smooth 3D A* steering, swimming & world actions)
		locomotion.tickSteering(level);
		locomotion.swimController().tickPassive(level);

		// 4. Priority-layered Gaze controller (20 Hz; yields body/head pitch while horizontally diving/swimming)
		boolean moving = locomotion.isActive() || !companion.getNavigation().isDone();
		if (!locomotion.swimController().isHorizontalSwimActive()) {
			gaze.tick(moving, gameTime);
		}
	}

	public void resetOnCancel(ServerLevel level) {
		locomotion.clear();
		gaze.clearAll();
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
		Map<Identifier, String> bb = runner.blackboard().snapshot(gameTime);
		sb.append("  Blackboard (").append(bb.size()).append("): ").append(bb);
	}

	/**
	 * Compact brain state summary ready for Stage 6 AI Dialogue context builders.
	 */
	public String describeStateForDialogue() {
		BtDebugger dbg = btRunner().debugger();
		String task = companion.taskQueue().activeTask().map(t -> t.taskId().toString()).orElse("none");
		String request = companion.requestQueue().activeRequest()
				.map(r -> r.instance().requestId().toString()).orElse("none");
		return "branch=" + dbg.activeBranchId() + ", task=" + task + ", request=" + request
				+ ", tactical=" + locomotion.lastTacticalNote() + ", bagItems=" + companion.inventory().countTotalItems();
	}
}
