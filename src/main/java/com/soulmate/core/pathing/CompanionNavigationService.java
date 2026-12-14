package com.soulmate.core.pathing;

import com.soulmate.ai.mind.WaypointGraphRouter;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.ai.pathing.AStarPathfinder;
import com.soulmate.ai.pathing.DynamicPathPenalties;
import com.soulmate.ai.tactical.PersonalSpaceSolver;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.PathCapabilities;
import com.soulmate.api.pathing.PathResult;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.brain.GazeController;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/**
 * Core navigation service embedded in SoulMate's kernel: owns budgeted 3D A* planning,
 * smooth 20 Hz path execution via {@link AStarPathExecutor}, replanning, and {@code /companion pathdebug} particles.
 */
public final class CompanionNavigationService {
	private static final long REPLAN_COOLDOWN_TICKS = 10L;
	private static final long PARTICLE_INTERVAL_TICKS = 6L;
	// With indexed heap + ChunkSection fast-path, 512 nodes takes < 0.4ms on fast PCs,
	// while the 1.5ms nanosecond ceiling guarantees zero TPS drops on weak CPUs.
	private static final int INITIAL_BURST_NODES = 512;
	private static final int NODES_PER_SERVER_TICK = 256;

	private final CompanionEntity companion;
	private final ScaffoldTracker scaffolds = new ScaffoldTracker();
	private final DynamicPathPenalties failureHeatmap = new DynamicPathPenalties();
	private final CompanionSwimController swimController;
	private final AStarPathExecutor executor;

	private AStarPathfinder.Goal activeGoal;
	private AStarPathfinder.BudgetedJob activeJob;
	private MinecraftTerrainView probeTerrain;
	private PathResult lastResult;
	private double activeSpeed = 1.06;
	private boolean activeAllowModifyTerrain = false;
	private boolean trackingOwner = false;
	private boolean lastJobFailed = false;
	private String lastTacticalNote = "idle";
	private long lastPlanGameTime = Long.MIN_VALUE;
	private long lastParticleGameTime = Long.MIN_VALUE;
	private boolean pathDebugEnabled = false;

	public CompanionNavigationService(CompanionEntity companion) {
		this.companion = companion;
		this.swimController = new CompanionSwimController(companion);
		this.executor = new AStarPathExecutor(companion, scaffolds, swimController);
	}

	public CompanionSwimController swimController() {
		return swimController;
	}

	public ScaffoldTracker scaffolds() {
		return scaffolds;
	}

	public DynamicPathPenalties failureHeatmap() {
		return failureHeatmap;
	}

	public void setLastTacticalNote(String note) {
		this.lastTacticalNote = (note == null || note.isBlank()) ? "idle" : note;
	}

	public String lastTacticalNote() {
		return lastTacticalNote;
	}

	public boolean togglePathDebug() {
		pathDebugEnabled = !pathDebugEnabled;
		return pathDebugEnabled;
	}

	/**
	 * Smooth 20 Hz tick called from {@link CompanionEntity#customServerAiStep(ServerLevel)}.
	 */
	public void tickSteering(ServerLevel level) {
		if (activeJob != null) {
			long timeBudget = GlobalPathingBudget.allocateForStep(SoulMateConfig.current().astarTimeBudgetNanos());
			if (timeBudget > 0L) {
				long t0 = System.nanoTime();
				PathResult result = activeJob.step(NODES_PER_SERVER_TICK, timeBudget);
				GlobalPathingBudget.recordSpent(System.nanoTime() - t0);
				lastResult = result;
				if (result.status() != PathResult.Status.IN_PROGRESS) {
					activeJob = null;
					if (result.hasUsablePath()) {
						lastJobFailed = false;
						executor.setPath(result.steps(), activeSpeed, level.getGameTime());
					} else if (!result.isFound()) {
						lastJobFailed = true;
						executor.clearPath();
					}
				}
			}
		}

		AStarPathExecutor.ExecState state = executor.tick(level);
		if (state == AStarPathExecutor.ExecState.NEEDS_REPLAN && activeGoal != null) {
			long now = level.getGameTime();
			BlockPos3i failedPos = executor.consumeLastFailedStepPos();
			if (failedPos != null) {
				failureHeatmap.recordFailure(failedPos.x(), failedPos.y(), failedPos.z(), 24.0, 200L, now);
			}
			if (now - lastPlanGameTime >= REPLAN_COOLDOWN_TICKS) {
				startJob(level, activeGoal, activeAllowModifyTerrain);
			}
		}
		if (isActive() && !executor.isBusyAction() && activeGoal != null) {
			updateDestinationGaze(level);
		}
		if (pathDebugEnabled && executor.hasActivePath()) {
			long now = level.getGameTime();
			if (now - lastParticleGameTime >= PARTICLE_INTERVAL_TICKS) {
				lastParticleGameTime = now;
				PathDebugRenderer.spawnPathParticles(level, executor.remainingSteps());
			}
		}
	}

	public PathStepStatus stepNavigateToGoal(
			ServerLevel level,
			AStarPathfinder.Goal goal,
			double speed,
			boolean allowModifyTerrain) {
		this.trackingOwner = false;
		return stepNavigateToGoalInternal(level, goal, speed, allowModifyTerrain);
	}

	private PathStepStatus stepNavigateToGoalInternal(
			ServerLevel level,
			AStarPathfinder.Goal goal,
			double speed,
			boolean allowModifyTerrain) {
		double effectiveSpeed = speed * companion.brain().skillModifiers().moveSpeedMultiplier();
		this.activeSpeed = effectiveSpeed;
		this.activeAllowModifyTerrain = allowModifyTerrain;

		MinecraftTerrainView liveTerrain = acquireProbeTerrain(level);
		if (goal.isSatisfied(liveTerrain, companion.getBlockX(), companion.getBlockY(), companion.getBlockZ())) {
			clear();
			return PathStepStatus.ARRIVED;
		}

		boolean goalChanged = activeGoal == null || !activeGoal.equals(goal);
		if (goalChanged) {
			activeGoal = goal;
			// Keep following the current path smoothly while the new A* job computes, instead of stopping dead mid-stride
			startJob(level, goal, allowModifyTerrain);
		}

		if (activeJob != null) {
			long timeBudget = GlobalPathingBudget.allocateForStep(SoulMateConfig.current().astarTimeBudgetNanos());
			if (timeBudget <= 0L) {
				return PathStepStatus.PLANNING;
			}
			long t0 = System.nanoTime();
			PathResult result = activeJob.step(INITIAL_BURST_NODES, timeBudget);
			GlobalPathingBudget.recordSpent(System.nanoTime() - t0);
			lastResult = result;
			if (result.status() == PathResult.Status.IN_PROGRESS) {
				return PathStepStatus.PLANNING;
			}
			activeJob = null;
			if (result.isFound() || result.isPartial()) {
				lastJobFailed = false;
				if (result.steps().isEmpty()) {
					return PathStepStatus.ARRIVED;
				}
				executor.setPath(result.steps(), this.activeSpeed, level.getGameTime());
				return PathStepStatus.MOVING;
			}
			lastJobFailed = false;
			activeGoal = null;
			executor.clearPath();
			return PathStepStatus.UNREACHABLE;
		}

		if (executor.hasActivePath()) {
			return PathStepStatus.MOVING;
		}
		if (lastJobFailed) {
			lastJobFailed = false;
			activeGoal = null;
			return PathStepStatus.UNREACHABLE;
		}

		// Path finished executing — verify arrival or replan once
		if (goal.isSatisfied(liveTerrain, companion.getBlockX(), companion.getBlockY(), companion.getBlockZ())) {
			clear();
			return PathStepStatus.ARRIVED;
		}
		long now = level.getGameTime();
		if (now - lastPlanGameTime >= REPLAN_COOLDOWN_TICKS) {
			startJob(level, goal, allowModifyTerrain);
			return PathStepStatus.PLANNING;
		}
		return PathStepStatus.MOVING;
	}

	public PathStepStatus stepNavigateToOwner(ServerLevel level, ServerPlayer owner, double stopDistance, double speed) {
		double effectiveSpeed = speed * companion.brain().skillModifiers().moveSpeedMultiplier();
		this.trackingOwner = true;
		this.activeSpeed = effectiveSpeed;
		this.executor.setMoveSpeed(effectiveSpeed);
		OwnerTarget resolved = resolveOwnerNavTarget(level, owner, stopDistance);
		AStarPathfinder.Goal goal = AStarPathfinder.Goal.near(
				resolved.pos().x(), resolved.pos().y(), resolved.pos().z(), resolved.reach());
		// Replan promptly when owner moves >= 2 blocks, while avoiding cancelling active breaks/pillars/jumps
		if (activeGoal != null && (executor.hasActivePath() || activeJob != null)) {
			int dx = goal.targetX() - activeGoal.targetX();
			int dy = goal.targetY() - activeGoal.targetY();
			int dz = goal.targetZ() - activeGoal.targetZ();
			int driftSq = dx * dx + dy * dy + dz * dz;
			int thresholdSq = (executor.isBusyAction() || swimController.isResurfacingForAir()) ? 144 : 4;
			if (driftSq < thresholdSq) {
				return activeJob != null ? PathStepStatus.PLANNING : PathStepStatus.MOVING;
			}
		}
		return stepNavigateToGoalInternal(level, goal, speed, SoulMateConfig.current().allowTerrainModification());
	}

	private record OwnerTarget(BlockPos3i pos, double reach) {
	}

	public enum Reachability {
		REACHABLE,
		UNREACHABLE,
		BUDGET_EXHAUSTED
	}

	public Reachability checkReachability(
			ServerLevel level, int targetX, int targetY, int targetZ, double reachRadius, boolean allowBreak) {
		long timeBudget = GlobalPathingBudget.allocateForStep(SoulMateConfig.current().astarTimeBudgetNanos());
		if (timeBudget <= 0L) {
			return Reachability.BUDGET_EXHAUSTED;
		}
		MinecraftTerrainView terrain = new MinecraftTerrainView(companion, level);
		PathCapabilities caps = buildCapabilities(allowBreak).withBudget(600, 600);
		BlockPos3i start = resolveStartPos(level);
		AStarPathfinder.Goal goal = AStarPathfinder.Goal.blockReach(targetX, targetY, targetZ, reachRadius, false, true);
		AStarPathfinder.BudgetedJob probe = new AStarPathfinder.BudgetedJob(terrain, start, goal, caps);
		long t0 = System.nanoTime();
		PathResult res = probe.step(600, timeBudget);
		GlobalPathingBudget.recordSpent(System.nanoTime() - t0);
		lastResult = res;
		if (res.isFound()) {
			return Reachability.REACHABLE;
		}
		return res.status() == PathResult.Status.IN_PROGRESS
				? Reachability.BUDGET_EXHAUSTED
				: Reachability.UNREACHABLE;
	}

	/**
	 * Returns {@code true} unless the target is definitively {@link Reachability#UNREACHABLE};
	 * budget exhaustion does not falsely blacklist valid targets under load.
	 */
	public boolean isReachable(ServerLevel level, int targetX, int targetY, int targetZ, double reachRadius, boolean allowBreak) {
		return checkReachability(level, targetX, targetY, targetZ, reachRadius, allowBreak) != Reachability.UNREACHABLE;
	}

	public void clear() {
		activeGoal = null;
		activeJob = null;
		trackingOwner = false;
		lastJobFailed = false;
		executor.clearPath();
	}

	/**
	 * Locks the companion's gaze steadily onto the owner (when following) or the destination block/point (when executing an order).
	 * {@link CompanionEntity}'s custom LookControl still clamps head yaw to +/-65 degrees of the body so it never twists backward.
	 */
	private void updateDestinationGaze(ServerLevel level) {
		double gx;
		double gy;
		double gz;
		if (trackingOwner && companion.ownerUuid() != null) {
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(companion.ownerUuid());
			if (owner != null && owner.level() == level) {
				gx = owner.getX();
				gy = owner.getEyeY();
				gz = owner.getZ();
			} else {
				gx = activeGoal.targetX() + 0.5;
				gy = activeGoal.targetY() + 1.55;
				gz = activeGoal.targetZ() + 0.5;
			}
		} else {
			gx = activeGoal.targetX() + 0.5;
			gy = activeGoal.targetY() + (activeGoal.eyeReach() ? 0.5 : 1.55);
			gz = activeGoal.targetZ() + 0.5;
		}
		companion.brain().gaze().request(
				GazeController.Priority.NAVIGATION_DEST, gx, gy, gz, 2L, level.getGameTime());
	}

	public boolean isActive() {
		return activeJob != null || executor.hasActivePath();
	}

	public String debugSummary() {
		if (lastResult == null) {
			return "idle";
		}
		return String.format(
				Locale.ROOT,
				"%s | steps=%d (rem=%d) | expanded=%d | %.2fms | scaffolds=%d | tactical=%s | debugParticles=%s",
				lastResult.status(),
				lastResult.steps().size(),
				executor.remainingSteps().size(),
				lastResult.expandedNodes(),
				lastResult.elapsedMillis(),
				scaffolds.size(),
				lastTacticalNote,
				pathDebugEnabled ? "on" : "off");
	}

	private void startJob(ServerLevel level, AStarPathfinder.Goal goal, boolean allowModifyTerrain) {
		lastPlanGameTime = level.getGameTime();
		lastJobFailed = false;
		MinecraftTerrainView terrain = new MinecraftTerrainView(companion, level);
		BlockPos3i start = resolveStartPos(level);
		AStarPathfinder.Goal effectiveGoal = goal;
		var wpOpt = companion.brain().memoryStore().peek(WaypointMemory.TYPE)
				.flatMap(wm -> WaypointGraphRouter.nextIntermediateWaypoint(
						wm, start, new BlockPos3i(goal.targetX(), goal.targetY(), goal.targetZ())));
		if (wpOpt.isPresent()) {
			BlockPos3i hop = wpOpt.get();
			effectiveGoal = AStarPathfinder.Goal.near(hop.x(), hop.y(), hop.z(), 3.0);
			lastTacticalNote = "waypoint_hop:" + hop.x() + "," + hop.y() + "," + hop.z();
		}
		activeJob = new AStarPathfinder.BudgetedJob(terrain, start, effectiveGoal, buildCapabilities(allowModifyTerrain));
	}

	/**
	 * Projects an airborne companion downward to the true standing floor so mid-jump or mid-fall replans
	 * never assume the companion is standing on air and emit impossible STEP_UP steps out of 2-block pits.
	 */
	private BlockPos3i resolveStartPos(ServerLevel level) {
		int x = companion.getBlockX();
		int y = companion.getBlockY();
		int z = companion.getBlockZ();
		if (companion.onGround() || companion.isInWater() || companion.onClimbable()) {
			return new BlockPos3i(x, y, z);
		}
		net.minecraft.core.BlockPos.MutableBlockPos cursor = new net.minecraft.core.BlockPos.MutableBlockPos(x, y - 1, z);
		int minY = Math.max(level.getMinY(), y - 6);
		while (cursor.getY() >= minY) {
			var state = level.getBlockState(cursor);
			if (!state.getFluidState().isEmpty() || state.is(net.minecraft.tags.BlockTags.CLIMBABLE)) {
				return new BlockPos3i(x, cursor.getY(), z);
			}
			if (!state.getCollisionShape(level, cursor).isEmpty()) {
				return new BlockPos3i(x, cursor.getY() + 1, z);
			}
			cursor.setY(cursor.getY() - 1);
		}
		return new BlockPos3i(x, y, z);
	}

	private MinecraftTerrainView acquireProbeTerrain(ServerLevel level) {
		if (probeTerrain == null) {
			probeTerrain = new MinecraftTerrainView(companion, level, scaffolds, failureHeatmap, false);
		} else {
			probeTerrain.reset(level, false);
		}
		return probeTerrain;
	}

	private PathCapabilities buildCapabilities(boolean allowModifyTerrain) {
		SoulMateConfig cfg = SoulMateConfig.current();
		boolean canModify = allowModifyTerrain && cfg.allowTerrainModification();
		int placeable = canModify ? companion.inventory().countPlaceableBlocks(companion) : 0;
		int maxNodes = cfg.astarMaxNodes();
		int dropHeight = PathCapabilities.FULL_DEFAULT.maxDropHeight()
				+ companion.brain().skillModifiers().extraSafeDropHeight();
		return PathCapabilities.FULL_DEFAULT
				.withBreakBlocks(canModify)
				.withPlaceBlocks(placeable)
				.withMaxDropHeight(dropHeight)
				.withBudget(maxNodes, maxNodes);
	}

	/**
	 * Predictive lead pursuit when the owner is running, or polite side/rear flank positioning
	 * via {@link PersonalSpaceSolver} when the owner is calm and the companion is on dry land
	 * (with tight reach 0.85 onto the chosen flank cell so it never stacks with stopDistance).
	 */
	private OwnerTarget resolveOwnerNavTarget(ServerLevel level, ServerPlayer owner, double defaultStopDistance) {
		BlockPos3i base = projectOwnerFloor(level, owner);
		double ownerDistSq = companion.distanceToSqr(owner);
		var vel = owner.getDeltaMovement();
		double vh = Math.hypot(vel.x, vel.z);

		// During calm free-time follow when solidly standing on dry ground, choose a polite flank beside/behind the owner
		// (never flip targets to a flank while swimming or mid-air hopping onto a river bank!)
		boolean freeFollow = companion.taskQueue().activeTask().isEmpty()
				&& companion.requestQueue().activeRequest().isEmpty()
				&& companion.onGround()
				&& !companion.isInWater();
		if (freeFollow && vh < 0.08 && !owner.isSprinting() && ownerDistSq <= 100.0) {
			double[][] flanks = PersonalSpaceSolver.computePoliteFlankOffsets(owner.getYRot(), 2.2);
			net.minecraft.core.BlockPos.MutableBlockPos p = new net.minecraft.core.BlockPos.MutableBlockPos();
			BlockPos3i bestFlank = null;
			double bestDistSq = Double.POSITIVE_INFINITY;
			for (int i = 0; i < flanks.length; i++) {
				int fx = net.minecraft.util.Mth.floor(owner.getX() + flanks[i][0]);
				int fz = net.minecraft.util.Mth.floor(owner.getZ() + flanks[i][1]);
				for (int dy = 1; dy >= -1; dy--) {
					int fy = base.y() + dy;
					if (isStandableDryCell(level, p, fx, fy, fz)) {
						double dSq = companion.distanceToSqr(fx + 0.5, fy, fz + 0.5);
						if (dSq < bestDistSq) {
							bestDistSq = dSq;
							bestFlank = new BlockPos3i(fx, fy, fz);
						}
						break;
					}
				}
			}
			if (bestFlank != null) {
				// Walk cleanly onto the standable flank cell itself (tight 0.85 reach) instead of stacking defaultStopDistance!
				return new OwnerTarget(bestFlank, 0.85);
			}
		}

		if (ownerDistSq <= 25.0) {
			return new OwnerTarget(base, defaultStopDistance);
		}
		if (vh < 0.14 && !owner.isSprinting()) {
			return new OwnerTarget(base, defaultStopDistance);
		}
		double leadDist = 1.8;
		int lx;
		int lz;
		if (vh >= 0.08) {
			lx = net.minecraft.util.Mth.floor(owner.getX() + (vel.x / vh) * leadDist);
			lz = net.minecraft.util.Mth.floor(owner.getZ() + (vel.z / vh) * leadDist);
		} else {
			double yawRad = Math.toRadians(owner.getYRot());
			lx = net.minecraft.util.Mth.floor(owner.getX() - Math.sin(yawRad) * leadDist);
			lz = net.minecraft.util.Mth.floor(owner.getZ() + Math.cos(yawRad) * leadDist);
		}
		if (lx == base.x() && lz == base.z()) {
			return new OwnerTarget(base, defaultStopDistance);
		}
		net.minecraft.core.BlockPos.MutableBlockPos p = new net.minecraft.core.BlockPos.MutableBlockPos();
		for (int dy = 1; dy >= -1; dy--) {
			int ly = base.y() + dy;
			if (isStandableDryCell(level, p, lx, ly, lz)) {
				return new OwnerTarget(new BlockPos3i(lx, ly, lz), defaultStopDistance);
			}
		}
		return new OwnerTarget(base, defaultStopDistance);
	}

	private static boolean isStandableDryCell(
			ServerLevel level, net.minecraft.core.BlockPos.MutableBlockPos p, int x, int y, int z) {
		return level.getBlockState(p.set(x, y, z)).getCollisionShape(level, p).isEmpty()
				&& level.getBlockState(p.set(x, y + 1, z)).getCollisionShape(level, p).isEmpty()
				&& level.getFluidState(p.set(x, y, z)).isEmpty()
				&& !level.getBlockState(p.set(x, y - 1, z)).getCollisionShape(level, p).isEmpty();
	}

	private static BlockPos3i projectOwnerFloor(ServerLevel level, ServerPlayer owner) {
		int x = owner.getBlockX();
		int y = owner.getBlockY();
		int z = owner.getBlockZ();
		if (owner.onGround() || owner.isInWater()) {
			return new BlockPos3i(x, y, z);
		}
		net.minecraft.core.BlockPos.MutableBlockPos cursor = new net.minecraft.core.BlockPos.MutableBlockPos(x, y, z);
		int minY = Math.max(level.getMinY(), y - 20);
		while (cursor.getY() > minY) {
			if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
				return new BlockPos3i(x, cursor.getY() + 1, z);
			}
			cursor.setY(cursor.getY() - 1);
		}
		return new BlockPos3i(x, y, z);
	}
}
