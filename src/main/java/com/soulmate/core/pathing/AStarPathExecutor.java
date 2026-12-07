package com.soulmate.core.pathing;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

import java.util.List;

/**
 * Lightweight 20 Hz coordinator for 3D A* {@link MoveStep} plans.
 * Manages waypoint cursor, arrival/replan/stall guards, and delegates physical execution to
 * {@link TravelStepHandler}, {@link DoorGateStepHandler}, and {@link TerrainActionStepHandler}.
 */
public final class AStarPathExecutor {
	public enum ExecState {
		IDLE,
		EXECUTING,
		COMPLETED,
		NEEDS_REPLAN
	}

	private static final double ARRIVAL_HORIZ_SQ = 0.45 * 0.45;
	private static final long MAX_STEP_STALL_TICKS = 35L;

	private final CompanionEntity companion;
	private final CompanionSwimController swimController;
	private final TravelStepHandler travelHandler;
	private final DoorGateStepHandler doorGateHandler;
	private final TerrainActionStepHandler terrainHandler;
	private final BlockPos.MutableBlockPos swimCheckCursor = new BlockPos.MutableBlockPos();

	private List<MoveStep> steps = List.of();
	private int stepIndex = 0;
	private double moveSpeed = 1.06;
	private long stepStartedTick = 0L;
	private BlockPos3i lastFailedStepPos = null;

	public AStarPathExecutor(CompanionEntity companion, ScaffoldTracker scaffolds, CompanionSwimController swimController) {
		this.companion = companion;
		this.swimController = swimController;
		this.travelHandler = new TravelStepHandler(companion, swimController);
		this.doorGateHandler = new DoorGateStepHandler(companion);
		this.terrainHandler = new TerrainActionStepHandler(companion, scaffolds, travelHandler);
	}

	public void setPath(List<MoveStep> newSteps, double speed, long gameTime) {
		terrainHandler.clearBreakState();
		this.steps = newSteps != null ? List.copyOf(newSteps) : List.of();
		this.stepIndex = 0;
		this.moveSpeed = speed;
		this.stepStartedTick = gameTime;
		this.travelHandler.resetForStep();
		companion.clearLookTarget();
		skipAlreadyPassedLeadingSteps();
	}

	private void skipAlreadyPassedLeadingSteps() {
		int skipped = 0;
		while (skipped < 3 && stepIndex + 1 < steps.size()) {
			MoveStep cur = steps.get(stepIndex);
			MoveStep next = steps.get(stepIndex + 1);
			boolean curSimple = isSimpleTravel(cur.kind());
			if (!curSimple && cur.kind() != MoveStep.Kind.STEP_UP) {
				break;
			}
			double cdx = (cur.x() + 0.5) - companion.getX();
			double cdz = (cur.z() + 0.5) - companion.getZ();
			double ndx = (next.x() + 0.5) - companion.getX();
			double ndz = (next.z() + 0.5) - companion.getZ();
			double curSq = cdx * cdx + cdz * cdz;
			double nextSq = ndx * ndx + ndz * ndz;
			boolean skipStepUp = cur.kind() == MoveStep.Kind.STEP_UP
					&& companion.getY() >= cur.y() - 0.12
					&& (curSq <= 0.65 * 0.65 || (isSimpleTravel(next.kind()) && nextSq < curSq && nextSq <= 1.5 * 1.5));
			boolean skipSimple = curSimple
					&& ((curSq <= ARRIVAL_HORIZ_SQ && Math.abs(cur.y() - companion.getY()) <= 0.75)
							|| (isSimpleTravel(next.kind()) && nextSq < curSq && nextSq <= 1.5 * 1.5
									&& Math.abs(next.y() - companion.getY()) <= 1.35));
			if (skipStepUp || skipSimple) {
				stepIndex++;
				skipped++;
			} else {
				break;
			}
		}
	}

	public void setMoveSpeed(double speed) {
		this.moveSpeed = speed;
	}

	public void clearPath() {
		terrainHandler.clearBreakState();
		this.steps = List.of();
		this.stepIndex = 0;
		this.travelHandler.resetMotion();
	}

	public boolean hasActivePath() {
		return stepIndex < steps.size();
	}

	public boolean isActivelyBreaking() {
		return terrainHandler.isActivelyBreaking();
	}

	public boolean isBusyAction() {
		if (terrainHandler.isActivelyBreaking()) {
			return true;
		}
		if (stepIndex >= steps.size()) {
			return false;
		}
		MoveStep.Kind kind = steps.get(stepIndex).kind();
		if (kind == MoveStep.Kind.PILLAR_UP || kind == MoveStep.Kind.DESCEND_BREAK
				|| kind == MoveStep.Kind.PLACE_BRIDGE || kind == MoveStep.Kind.ACTIVATE_DOOR) {
			return true;
		}
		return !companion.onGround()
				&& (kind == MoveStep.Kind.STEP_UP || kind == MoveStep.Kind.JUMP_GAP || kind == MoveStep.Kind.SWIM);
	}

	public List<MoveStep> remainingSteps() {
		return stepIndex < steps.size() ? steps.subList(stepIndex, steps.size()) : List.of();
	}

	public BlockPos3i consumeLastFailedStepPos() {
		BlockPos3i pos = lastFailedStepPos;
		lastFailedStepPos = null;
		return pos;
	}

	public ExecState tick(ServerLevel level) {
		long now = level.getGameTime();
		doorGateHandler.tickPendingCloses(level, now);

		if (stepIndex >= steps.size()) {
			return ExecState.IDLE;
		}

		MoveStep step = steps.get(stepIndex);
		if (step.kind() == MoveStep.Kind.SWIM && swimController.isResurfacingForAir()) {
			// Pause stall watchdog while safely resurfacing to replenish oxygen
			stepStartedTick = now;
			return dispatchStep(level, step, now);
		}
		long effectiveStart = Math.max(stepStartedTick, terrainHandler.lastBreakFinishedTick());
		if (now - effectiveStart > MAX_STEP_STALL_TICKS
				&& step.kind() != MoveStep.Kind.BREAK_WALK
				&& step.kind() != MoveStep.Kind.DESCEND_BREAK
				&& !terrainHandler.isActivelyBreaking()) {
			lastFailedStepPos = step.pos();
			clearPath();
			return ExecState.NEEDS_REPLAN;
		}

		double tx = step.x() + 0.5, ty = step.y(), tz = step.z() + 0.5;
		double dx = tx - companion.getX();
		double dy = ty - companion.getY();
		double dz = tz - companion.getZ();
		double horizSq = dx * dx + dz * dz;

		if (companion.onGround() && dy > 1.25
				&& step.kind() != MoveStep.Kind.CLIMB
				&& step.kind() != MoveStep.Kind.PILLAR_UP
				&& step.kind() != MoveStep.Kind.SWIM
				&& !terrainHandler.isActivelyBreaking()) {
			lastFailedStepPos = step.pos();
			clearPath();
			return ExecState.NEEDS_REPLAN;
		}

		boolean actionPending = doorGateHandler.isActionPending(level, step)
				|| terrainHandler.isActionPending(level, step);
		boolean requireLanding = step.kind() == MoveStep.Kind.STEP_UP
				|| step.kind() == MoveStep.Kind.PILLAR_UP
				|| step.kind() == MoveStep.Kind.JUMP_GAP
				|| step.kind() == MoveStep.Kind.DESCEND_BREAK;
		boolean upwardStep = step.kind() == MoveStep.Kind.STEP_UP
				|| step.kind() == MoveStep.Kind.PILLAR_UP
				|| step.kind() == MoveStep.Kind.JUMP_GAP
				|| step.kind() == MoveStep.Kind.BREAK_WALK;
		boolean isSwim = step.kind() == MoveStep.Kind.SWIM;
		boolean isSwimShoreExit = isSwim
				&& !level.getFluidState(swimCheckCursor.set(step.x(), step.y(), step.z())).is(FluidTags.WATER);
		boolean verticalArrived;
		if (isSwim) {
			if (isSwimShoreExit) {
				verticalArrived = companion.getY() >= ty - 0.18 && companion.getY() <= ty + 0.85;
			} else if (companion.isInWater()) {
				// Diving ~1 block below surface waypoints is intentional once already swimming in water
				verticalArrived = Math.abs(dy) <= 1.45;
			} else {
				// Still stepping off dry land into water: must actually enter the water first!
				verticalArrived = false;
			}
		} else if (upwardStep) {
			verticalArrived = companion.getY() >= ty - 0.18 && companion.getY() <= ty + 0.85;
		} else {
			verticalArrived = Math.abs(dy) <= 0.65;
		}
		boolean landedOrNotRequired = !requireLanding || companion.onGround();

		boolean flatOrDrop = isSimpleTravel(step.kind());
		boolean jumpOrStep = step.kind() == MoveStep.Kind.JUMP_GAP || step.kind() == MoveStep.Kind.STEP_UP;
		boolean nextIsSimple = stepIndex + 1 < steps.size() && isSimpleTravel(steps.get(stepIndex + 1).kind());
		double effectiveArrivSq;
		if (isSwim && !isSwimShoreExit && companion.isInWater()) {
			effectiveArrivSq = 0.85 * 0.85;
		} else if (step.kind() == MoveStep.Kind.JUMP_GAP && nextIsSimple) {
			// Overshooting the landing center slightly after a running jump is normal — never turn 180 deg back to touch 0.45!
			effectiveArrivSq = 0.72 * 0.72;
		} else if ((flatOrDrop || step.kind() == MoveStep.Kind.STEP_UP) && nextIsSimple) {
			effectiveArrivSq = 0.62 * 0.62;
		} else {
			effectiveArrivSq = ARRIVAL_HORIZ_SQ;
		}

		boolean passedIntoNext = false;
		boolean canPassThrough = flatOrDrop || (jumpOrStep && companion.onGround());
		if (canPassThrough && nextIsSimple && !actionPending && !terrainHandler.isActivelyBreaking()) {
			int lookLimit = flatOrDrop ? Math.min(steps.size() - 1, stepIndex + 2) : (stepIndex + 1);
			for (int k = stepIndex + 1; k <= lookLimit; k++) {
				MoveStep next = steps.get(k);
				if (!isSimpleTravel(next.kind())) {
					break;
				}
				double ndx = (next.x() + 0.5) - companion.getX();
				double ndz = (next.z() + 0.5) - companion.getZ();
				double nextHorizSq = ndx * ndx + ndz * ndz;
				double passRadiusSq = (step.kind() == MoveStep.Kind.DROP_DOWN || step.kind() == MoveStep.Kind.JUMP_GAP)
						? (1.50 * 1.50)
						: (1.25 * 1.25);
				boolean heightOk = jumpOrStep
						? (companion.getY() >= Math.min(ty, next.y()) - 0.18 && Math.abs(next.y() - companion.getY()) <= 1.35)
						: Math.abs(next.y() - companion.getY()) <= 1.35;
				if (nextHorizSq < horizSq && nextHorizSq <= passRadiusSq && heightOk) {
					passedIntoNext = true;
					break;
				}
			}
		}

		if (!terrainHandler.isActivelyBreaking() && !actionPending
				&& (passedIntoNext || (horizSq <= effectiveArrivSq && verticalArrived && landedOrNotRequired))) {
			advanceStep(now);
			if (stepIndex >= steps.size()) {
				travelHandler.resetMotion();
				return ExecState.COMPLETED;
			}
			step = steps.get(stepIndex);
		}

		return dispatchStep(level, step, now);
	}

	private ExecState dispatchStep(ServerLevel level, MoveStep step, long now) {
		return switch (step.kind()) {
			case WALK, DIAGONAL, DROP_DOWN, STEP_UP, JUMP_GAP, SWIM, CLIMB -> {
				travelHandler.execute(level, step, steps, stepIndex, moveSpeed);
				yield ExecState.EXECUTING;
			}
			case OPEN_DOOR, OPEN_GATE, ACTIVATE_DOOR -> {
				doorGateHandler.execute(level, step, moveSpeed, now);
				yield ExecState.EXECUTING;
			}
			case PLACE_BRIDGE, PILLAR_UP, BREAK_WALK, DESCEND_BREAK -> {
				ExecState res = terrainHandler.execute(level, step, moveSpeed, now);
				if (res == ExecState.NEEDS_REPLAN) {
					clearPath();
				} else if (res == ExecState.COMPLETED) {
					advanceStep(now);
					yield ExecState.EXECUTING;
				}
				yield res;
			}
		};
	}

	private void advanceStep(long now) {
		stepIndex++;
		stepStartedTick = now;
		travelHandler.resetForStep();
	}

	private static boolean isSimpleTravel(MoveStep.Kind kind) {
		return kind == MoveStep.Kind.WALK || kind == MoveStep.Kind.DIAGONAL || kind == MoveStep.Kind.DROP_DOWN;
	}
}
