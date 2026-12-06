package com.soulmate.core.pathing;

import com.soulmate.ai.pathing.AStarPathfinder;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.api.pathing.PathCapabilities;
import com.soulmate.api.pathing.PathResult;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;

/**
 * Core navigation service embedded in SoulMate's kernel: owns budgeted 3D A* planning,
 * smooth 20 Hz path execution via {@link AStarPathExecutor}, replanning, and {@code /companion pathdebug} particles.
 */
public final class CompanionNavigationService {
	private static final long REPLAN_COOLDOWN_TICKS = 10L;
	private static final long PARTICLE_INTERVAL_TICKS = 6L;
	private static final int INITIAL_BURST_NODES = 240;
	private static final int NODES_PER_SERVER_TICK = 128;

	private final CompanionEntity companion;
	private final ScaffoldTracker scaffolds = new ScaffoldTracker();
	private final AStarPathExecutor executor;

	private AStarPathfinder.Goal activeGoal;
	private AStarPathfinder.BudgetedJob activeJob;
	private PathResult lastResult;
	private double activeSpeed = 1.12;
	private boolean activeAllowModifyTerrain = false;
	private boolean trackingOwner = false;
	private boolean lastJobFailed = false;
	private String lastTacticalNote = "idle";
	private long lastPlanGameTime = Long.MIN_VALUE;
	private long lastParticleGameTime = Long.MIN_VALUE;
	private boolean pathDebugEnabled = false;

	public CompanionNavigationService(CompanionEntity companion) {
		this.companion = companion;
		this.executor = new AStarPathExecutor(companion, scaffolds);
	}

	public ScaffoldTracker scaffolds() {
		return scaffolds;
	}

	public void setLastTacticalNote(String note) {
		this.lastTacticalNote = (note == null || note.isBlank()) ? "idle" : note;
	}

	public String lastTacticalNote() {
		return lastTacticalNote;
	}

	public boolean isPathDebugEnabled() {
		return pathDebugEnabled;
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
			PathResult result = activeJob.step(NODES_PER_SERVER_TICK);
			lastResult = result;
			if (result.status() != PathResult.Status.IN_PROGRESS) {
				activeJob = null;
				if (result.isFound() && !result.steps().isEmpty()) {
					lastJobFailed = false;
					executor.setPath(result.steps(), activeSpeed, level.getGameTime());
				} else if (!result.isFound()) {
					lastJobFailed = true;
					executor.clearPath();
				}
			}
		}

		AStarPathExecutor.ExecState state = executor.tick(level);
		if (state == AStarPathExecutor.ExecState.NEEDS_REPLAN && activeGoal != null) {
			long now = level.getGameTime();
			if (now - lastPlanGameTime >= REPLAN_COOLDOWN_TICKS) {
				startJob(level, activeGoal, activeAllowModifyTerrain);
			}
		}
		if (isActive() && !executor.isActivelyBreaking() && activeGoal != null) {
			updateDestinationGaze(level);
		}
		if (pathDebugEnabled && executor.hasActivePath()) {
			long now = level.getGameTime();
			if (now - lastParticleGameTime >= PARTICLE_INTERVAL_TICKS) {
				lastParticleGameTime = now;
				spawnDebugParticles(level, executor.remainingSteps());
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
		this.activeSpeed = speed;
		this.activeAllowModifyTerrain = allowModifyTerrain;

		MinecraftTerrainView liveTerrain = new MinecraftTerrainView(companion, level);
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
			PathResult result = activeJob.step(INITIAL_BURST_NODES);
			lastResult = result;
			if (result.status() == PathResult.Status.IN_PROGRESS) {
				return PathStepStatus.PLANNING;
			}
			activeJob = null;
			if (result.isFound()) {
				lastJobFailed = false;
				if (result.steps().isEmpty()) {
					return PathStepStatus.ARRIVED;
				}
				executor.setPath(result.steps(), speed, level.getGameTime());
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
		this.trackingOwner = true;
		BlockPos3i ownerFloor = projectOwnerFloor(level, owner);
		AStarPathfinder.Goal goal = AStarPathfinder.Goal.near(
				ownerFloor.x(), ownerFloor.y(), ownerFloor.z(), stopDistance);
		// Replan only when owner moved significantly, and avoid cancelling an active break/pillar/mid-air jump
		if (activeGoal != null && (executor.hasActivePath() || activeJob != null)) {
			int dx = goal.targetX() - activeGoal.targetX();
			int dy = goal.targetY() - activeGoal.targetY();
			int dz = goal.targetZ() - activeGoal.targetZ();
			int driftSq = dx * dx + dy * dy + dz * dz;
			int thresholdSq = executor.isBusyAction() ? 144 : 9;
			if (driftSq < thresholdSq) {
				return activeJob != null ? PathStepStatus.PLANNING : PathStepStatus.MOVING;
			}
		}
		return stepNavigateToGoalInternal(level, goal, speed, true);
	}

	public boolean isReachable(ServerLevel level, int targetX, int targetY, int targetZ, double reachRadius, boolean allowBreak) {
		MinecraftTerrainView terrain = new MinecraftTerrainView(companion, level);
		PathCapabilities caps = buildCapabilities(allowBreak).withBudget(600, 600);
		BlockPos3i start = resolveStartPos(level);
		AStarPathfinder.Goal goal = AStarPathfinder.Goal.blockReach(targetX, targetY, targetZ, reachRadius, false, true);
		PathResult res = AStarPathfinder.findPath(terrain, start, goal, caps);
		lastResult = res;
		return res.isFound();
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
		double dx = gx - companion.getX();
		double dz = gz - companion.getZ();
		if (dx * dx + dz * dz < 0.36) {
			return;
		}
		companion.getLookControl().setLookAt(gx, gy, gz, 16.0f, 35.0f);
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
		activeJob = new AStarPathfinder.BudgetedJob(terrain, start, goal, buildCapabilities(allowModifyTerrain));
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

	private PathCapabilities buildCapabilities(boolean allowModifyTerrain) {
		int placeable = allowModifyTerrain ? companion.inventory().countPlaceableBlocks(companion) : 0;
		return PathCapabilities.FULL_DEFAULT
				.withBreakBlocks(allowModifyTerrain)
				.withPlaceBlocks(placeable);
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

	private static void spawnDebugParticles(ServerLevel level, List<MoveStep> steps) {
		int limit = Math.min(steps.size(), 24);
		for (int i = 0; i < limit; i++) {
			MoveStep step = steps.get(i);
			ParticleOptions particle = switch (step.kind()) {
				case WALK, DIAGONAL -> ParticleTypes.HAPPY_VILLAGER;
				case STEP_UP, JUMP_GAP, CLIMB -> ParticleTypes.CRIT;
				case DROP_DOWN -> ParticleTypes.MYCELIUM;
				case SWIM -> ParticleTypes.SPLASH;
				case OPEN_DOOR, OPEN_GATE, ACTIVATE_DOOR -> ParticleTypes.ENCHANT;
				case PLACE_BRIDGE, PILLAR_UP, BREAK_WALK, DESCEND_BREAK -> ParticleTypes.FLAME;
			};
			level.sendParticles(particle, step.x() + 0.5, step.y() + 0.35, step.z() + 0.5, 1, 0.05, 0.05, 0.05, 0.0);
		}
	}
}
