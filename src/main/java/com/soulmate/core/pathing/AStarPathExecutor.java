package com.soulmate.core.pathing;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.core.brain.GazeController;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.util.CompanionWorldOps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * Smooth 20 Hz physical executor for 3D A* {@link MoveStep} plans.
 * Handles walking, jumping, gap leaping, swimming, climbing, doors, fence gates, buttons/levers
 * (automatically closing doors, gates, and levers behind the companion), block bridging, pillaring, and obstacle breaking.
 */
public final class AStarPathExecutor {
	public enum ExecState {
		IDLE,
		EXECUTING,
		COMPLETED,
		NEEDS_REPLAN
	}

	private enum CloseKind {
		WOODEN_DOOR,
		FENCE_GATE,
		LEVER
	}

	private record PendingClose(BlockPos actionPos, BlockPos clearancePos, CloseKind kind, long openedAtTick) {
	}

	private static final double ARRIVAL_HORIZ_SQ = 0.45 * 0.45;
	private static final double CLOSE_CLEAR_DIST_SQ = 1.55 * 1.55;
	private static final long MAX_STEP_STALL_TICKS = 35L;
	private static final long CLOSE_SAFETY_TIMEOUT_TICKS = 80L;

	private final CompanionEntity companion;
	private final ScaffoldTracker scaffolds;
	private final List<PendingClose> pendingCloses = new ArrayList<>(4);

	private List<MoveStep> steps = List.of();
	private int stepIndex = 0;
	private double moveSpeed = 1.12;
	private long stepStartedTick = 0L;
	private boolean jumpTriggered = false;
	private BlockPos activeBreakPos = null;
	private float breakProgress = 0.0f;

	public AStarPathExecutor(CompanionEntity companion, ScaffoldTracker scaffolds) {
		this.companion = companion;
		this.scaffolds = scaffolds;
	}

	public void setPath(List<MoveStep> newSteps, double speed, long gameTime) {
		clearBreakState();
		this.steps = newSteps != null ? List.copyOf(newSteps) : List.of();
		this.stepIndex = 0;
		this.moveSpeed = speed;
		this.stepStartedTick = gameTime;
		this.jumpTriggered = false;
		companion.clearLookTarget();
		// Skip leading simple/STEP_UP steps we already moved onto or past while a multi-tick A* job was planning,
		// so the companion never snaps or turns 180 degrees backward to touch an old start-adjacent cell.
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

	public void clearPath() {
		clearBreakState();
		this.steps = List.of();
		this.stepIndex = 0;
		this.jumpTriggered = false;
	}

	public boolean hasActivePath() {
		return stepIndex < steps.size();
	}

	public boolean isActivelyBreaking() {
		return activeBreakPos != null;
	}

	/**
	 * True while executing an atomic interaction/climb/break that should not be cancelled by minor owner drift.
	 */
	public boolean isBusyAction() {
		if (activeBreakPos != null) {
			return true;
		}
		if (stepIndex >= steps.size()) {
			return false;
		}
		MoveStep.Kind kind = steps.get(stepIndex).kind();
		if (kind == MoveStep.Kind.PILLAR_UP
				|| kind == MoveStep.Kind.DESCEND_BREAK
				|| kind == MoveStep.Kind.PLACE_BRIDGE
				|| kind == MoveStep.Kind.ACTIVATE_DOOR) {
			return true;
		}
		return !companion.onGround()
				&& (kind == MoveStep.Kind.STEP_UP || kind == MoveStep.Kind.JUMP_GAP);
	}

	public List<MoveStep> remainingSteps() {
		return stepIndex < steps.size() ? steps.subList(stepIndex, steps.size()) : List.of();
	}

	/**
	 * Must be called every server tick (20 Hz) for smooth movement and guaranteed door/gate/lever closing behind.
	 */
	public ExecState tick(ServerLevel level) {
		long now = level.getGameTime();
		tickPendingCloses(level, now);

		if (stepIndex >= steps.size()) {
			return ExecState.IDLE;
		}

		MoveStep step = steps.get(stepIndex);
		if (now - stepStartedTick > MAX_STEP_STALL_TICKS
				&& step.kind() != MoveStep.Kind.BREAK_WALK
				&& step.kind() != MoveStep.Kind.DESCEND_BREAK
				&& activeBreakPos == null) {
			clearPath();
			return ExecState.NEEDS_REPLAN;
		}

		// Check arrival at current waypoint
		double tx = step.x() + 0.5;
		double ty = step.y();
		double tz = step.z() + 0.5;
		double dx = tx - companion.getX();
		double dy = ty - companion.getY();
		double dz = tz - companion.getZ();
		double horizSq = dx * dx + dz * dz;

		// Guard: a grounded mob cannot jump > 1.25 blocks; replan immediately if we fell below the step
		if (companion.onGround()
				&& dy > 1.25
				&& step.kind() != MoveStep.Kind.CLIMB
				&& step.kind() != MoveStep.Kind.PILLAR_UP
				&& step.kind() != MoveStep.Kind.SWIM
				&& activeBreakPos == null) {
			clearPath();
			return ExecState.NEEDS_REPLAN;
		}

		boolean actionPending = isActionPending(level, step);
		boolean requireLanding = step.kind() == MoveStep.Kind.STEP_UP
				|| step.kind() == MoveStep.Kind.PILLAR_UP
				|| step.kind() == MoveStep.Kind.JUMP_GAP
				|| step.kind() == MoveStep.Kind.DESCEND_BREAK;
		boolean upwardStep = step.kind() == MoveStep.Kind.STEP_UP
				|| step.kind() == MoveStep.Kind.PILLAR_UP
				|| step.kind() == MoveStep.Kind.JUMP_GAP
				|| step.kind() == MoveStep.Kind.BREAK_WALK;
		boolean verticalArrived = upwardStep
				? (companion.getY() >= ty - 0.18 && companion.getY() <= ty + 0.85)
				: (Math.abs(dy) <= 0.65);
		boolean landedOrNotRequired = !requireLanding || companion.onGround();

		boolean flatOrDrop = step.kind() == MoveStep.Kind.WALK
				|| step.kind() == MoveStep.Kind.DIAGONAL
				|| step.kind() == MoveStep.Kind.DROP_DOWN;
		boolean nextIsSimple = stepIndex + 1 < steps.size()
				&& isSimpleTravel(steps.get(stepIndex + 1).kind());
		double effectiveArrivSq = (flatOrDrop && nextIsSimple) ? (0.62 * 0.62) : ARRIVAL_HORIZ_SQ;
		boolean passedIntoNext = false;
		if (flatOrDrop && nextIsSimple && !actionPending && activeBreakPos == null) {
			MoveStep next = steps.get(stepIndex + 1);
			double ndx = (next.x() + 0.5) - companion.getX();
			double ndz = (next.z() + 0.5) - companion.getZ();
			double nextHorizSq = ndx * ndx + ndz * ndz;
			// Prevent 180-degree mid-air spin when overshooting a downhill DROP_DOWN/WALK waypoint into the next cell
			if (nextHorizSq < horizSq && nextHorizSq <= 1.25 * 1.25 && Math.abs(next.y() - companion.getY()) <= 1.35) {
				passedIntoNext = true;
			}
		}

		if (activeBreakPos == null && !actionPending
				&& (passedIntoNext || (horizSq <= effectiveArrivSq && verticalArrived && landedOrNotRequired))) {
			advanceStep(now);
			if (stepIndex >= steps.size()) {
				return ExecState.COMPLETED;
			}
			step = steps.get(stepIndex);
		}

		return executeStep(level, step, now);
	}

	private ExecState executeStep(ServerLevel level, MoveStep step, long now) {
		double tx = step.x() + 0.5;
		double ty = step.y();
		double tz = step.z() + 0.5;

		switch (step.kind()) {
			case WALK, DIAGONAL, DROP_DOWN -> {
				double dx = tx - companion.getX();
				double dz = tz - companion.getZ();
				double hSq = dx * dx + dz * dz;
				// While falling onto a DROP_DOWN landing cell we are already over, never steer backward into the cell center
				if (step.kind() == MoveStep.Kind.DROP_DOWN && !companion.onGround()
						&& companion.getY() > ty + 0.25 && hSq <= 0.65 * 0.65) {
					if (stepIndex + 1 < steps.size()) {
						MoveStep next = steps.get(stepIndex + 1);
						companion.getMoveControl().setWantedPosition(
								next.x() + 0.5, next.y(), next.z() + 0.5, moveSpeed * 0.75);
					}
					return ExecState.EXECUTING;
				}
				// Blend steering smoothly toward the next flat waypoint when already close to step[i]
				double steerX = tx;
				double steerY = ty;
				double steerZ = tz;
				if (step.kind() != MoveStep.Kind.DROP_DOWN && stepIndex + 1 < steps.size()) {
					MoveStep next = steps.get(stepIndex + 1);
					if ((next.kind() == MoveStep.Kind.WALK || next.kind() == MoveStep.Kind.DIAGONAL)
							&& next.y() == step.y() && hSq <= 0.75 * 0.75) {
						steerX = (tx + (next.x() + 0.5)) * 0.5;
						steerZ = (tz + (next.z() + 0.5)) * 0.5;
					}
				}
				companion.getMoveControl().setWantedPosition(steerX, steerY, steerZ, moveSpeed);
			}
			case STEP_UP -> {
				steerStepUp(tx, ty, tz);
			}
			case JUMP_GAP -> {
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed * 1.15);
				double dx = tx - companion.getX();
				double dz = tz - companion.getZ();
				double dist = Math.sqrt(dx * dx + dz * dz);
				// Trigger takeoff right at the leading edge for both 1-block (dist<=1.85) and 2-block (dist 2.20..2.75) gaps
				boolean readyNarrow = dist <= 1.85 && dist >= 0.80;
				boolean readyWide = dist >= 2.20 && dist <= 2.75;
				if (!jumpTriggered && companion.onGround() && (readyNarrow || readyWide)) {
					double horizBoost = readyWide ? 0.39 : 0.28;
					double upBoost = readyWide ? 0.46 : 0.44;
					jumpTriggered = true;
					companion.getJumpControl().jump();
					companion.setDeltaMovement(
							(dx / dist) * horizBoost,
							Math.max(companion.getDeltaMovement().y, upBoost),
							(dz / dist) * horizBoost);
				}
			}
			case SWIM -> {
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
				if (companion.isInWater() || (companion.onGround() && companion.getY() < ty - 0.1)) {
					companion.getJumpControl().jump();
				}
				if (ty > companion.getY() + 0.20 && companion.getY() >= ty - 0.05) {
					nudgeHorizontallyIfStalled(tx, tz, 0.09, 0.15);
				}
			}
			case CLIMB -> {
				double dx = tx - companion.getX();
				double dz = tz - companion.getZ();
				double vy = ty > companion.getY() ? 0.22 : -0.18;
				companion.setDeltaMovement(clamp(dx * 0.25, -0.18, 0.18), vy, clamp(dz * 0.25, -0.18, 0.18));
			}
			case OPEN_DOOR -> {
				if (step.interactPos() != null) {
					openWoodenDoor(level, toBlockPos(step.interactPos()), now);
				}
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
			}
			case OPEN_GATE -> {
				if (step.interactPos() != null) {
					openFenceGate(level, toBlockPos(step.interactPos()), now);
				}
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
			}
			case ACTIVATE_DOOR -> {
				if (step.interactPos() != null && step.secondaryPos() != null) {
					BlockPos actPos = toBlockPos(step.interactPos());
					BlockPos doorPos = toBlockPos(step.secondaryPos());
					if (!isDoorOpen(level, doorPos)) {
						if (companion.distanceToSqr(actPos.getX() + 0.5, actPos.getY() + 0.5, actPos.getZ() + 0.5) > 10.24) {
							companion.getMoveControl().setWantedPosition(
									actPos.getX() + 0.5, companion.getY(), actPos.getZ() + 0.5, moveSpeed);
							return ExecState.EXECUTING;
						}
						activateRedstoneForDoor(level, actPos, doorPos, now);
					}
				}
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
			}
			case PLACE_BRIDGE -> {
				if (step.interactPos() != null) {
					BlockPos placePos = toBlockPos(step.interactPos());
					if (level.getBlockState(placePos).getCollisionShape(level, placePos).isEmpty()) {
						if (!placeBlockFromBag(level, placePos, now)) {
							clearPath();
							return ExecState.NEEDS_REPLAN;
						}
					}
				}
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
			}
			case PILLAR_UP -> {
				if (step.interactPos() == null) {
					advanceStep(now);
					return ExecState.EXECUTING;
				}
				if (step.secondaryPos() != null) {
					BlockPos overheadPos = toBlockPos(step.secondaryPos());
					if (!level.getBlockState(overheadPos).getCollisionShape(level, overheadPos).isEmpty()) {
						ExecState overheadBreak = breakSingleTarget(level, overheadPos, false);
						if (overheadBreak != ExecState.COMPLETED) {
							return overheadBreak;
						}
					}
				}
				BlockPos underPos = toBlockPos(step.interactPos());
				double cx = underPos.getX() + 0.5;
				double cz = underPos.getZ() + 0.5;
				if (level.getBlockState(underPos).getCollisionShape(level, underPos).isEmpty()) {
					double hSq = (cx - companion.getX()) * (cx - companion.getX())
							+ (cz - companion.getZ()) * (cz - companion.getZ());
					if (hSq > 0.30 * 0.30 && companion.onGround()) {
						companion.getMoveControl().setWantedPosition(cx, companion.getY(), cz, moveSpeed);
						return ExecState.EXECUTING;
					}
					if (companion.getY() < underPos.getY() + 0.96) {
						if (companion.onGround()) {
							companion.getJumpControl().jump();
							companion.setDeltaMovement(0.0, 0.44, 0.0);
						} else {
							Vec3 vel = companion.getDeltaMovement();
							companion.setDeltaMovement(
									clamp((cx - companion.getX()) * 0.35, -0.12, 0.12),
									vel.y,
									clamp((cz - companion.getZ()) * 0.35, -0.12, 0.12));
						}
						return ExecState.EXECUTING;
					}
					if (!placeBlockFromBag(level, underPos, now)) {
						clearPath();
						return ExecState.NEEDS_REPLAN;
					}
					if (companion.getY() < underPos.getY() + 1.01) {
						companion.setPos(cx, underPos.getY() + 1.01, cz);
					}
					companion.setDeltaMovement(0.0, Math.min(companion.getDeltaMovement().y, 0.0), 0.0);
				}
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
			}
			case BREAK_WALK -> {
				ExecState breakState = handleBreakStep(level, step);
				if (breakState != ExecState.COMPLETED) {
					return breakState;
				}
				if (ty > companion.getY() + 0.25) {
					steerStepUp(tx, ty, tz);
				} else {
					companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
				}
			}
			case DESCEND_BREAK -> {
				if (step.interactPos() == null) {
					advanceStep(now);
					return ExecState.EXECUTING;
				}
				BlockPos floorPos = toBlockPos(step.interactPos());
				if (!level.getBlockState(floorPos).getCollisionShape(level, floorPos).isEmpty()) {
					if (isAnyPlayerStandingOn(level, floorPos)) {
						clearPath();
						return ExecState.NEEDS_REPLAN;
					}
					double cx = floorPos.getX() + 0.5;
					double cz = floorPos.getZ() + 0.5;
					double hSq = (cx - companion.getX()) * (cx - companion.getX())
							+ (cz - companion.getZ()) * (cz - companion.getZ());
					if (hSq > 0.30 * 0.30 && companion.onGround()) {
						companion.getMoveControl().setWantedPosition(cx, companion.getY(), cz, moveSpeed);
						return ExecState.EXECUTING;
					}
					Vec3 vel = companion.getDeltaMovement();
					companion.setDeltaMovement(
							clamp((cx - companion.getX()) * 0.30, -0.08, 0.08),
							vel.y,
							clamp((cz - companion.getZ()) * 0.30, -0.08, 0.08));
					ExecState breakState = breakSingleTarget(level, floorPos, true);
					if (breakState != ExecState.COMPLETED) {
						return breakState;
					}
				}
				Vec3 vel = companion.getDeltaMovement();
				companion.setDeltaMovement(
						clamp((tx - companion.getX()) * 0.25, -0.08, 0.08),
						vel.y,
						clamp((tz - companion.getZ()) * 0.25, -0.08, 0.08));
			}
		}
		return ExecState.EXECUTING;
	}

	private static boolean isSimpleTravel(MoveStep.Kind kind) {
		return kind == MoveStep.Kind.WALK
				|| kind == MoveStep.Kind.DIAGONAL
				|| kind == MoveStep.Kind.DROP_DOWN;
	}

	private void steerStepUp(double tx, double ty, double tz) {
		companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double horizDist = Math.hypot(dx, dz);
		if (companion.onGround() && companion.getY() < ty - 0.1) {
			// Match vanilla MoveControl jump range (~0.98 blocks from target center) so we never jump too early into the block face
			if (horizDist <= 0.98) {
				companion.getJumpControl().jump();
			}
		} else if (!companion.onGround() && companion.getY() >= ty - 0.02 && horizDist > 0.12) {
			// Pit-lip assist ONLY after feet clear the top surface (y >= ty - 0.02) and ONLY when stalled against a pit wall;
			// normal running climbs use pure vanilla MoveControl physics with zero velocity spikes or rubberbanding
			nudgeHorizontallyIfStalled(tx, tz, 0.09, 0.14);
		}
	}

	private void nudgeHorizontallyIfStalled(double tx, double tz, double stallThreshold, double assistSpeed) {
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double horizDist = Math.hypot(dx, dz);
		if (horizDist <= 0.12) {
			return;
		}
		double nx = dx / horizDist;
		double nz = dz / horizDist;
		Vec3 vel = companion.getDeltaMovement();
		double forwardSpeed = vel.x * nx + vel.z * nz;
		if (forwardSpeed < stallThreshold) {
			companion.setDeltaMovement(nx * assistSpeed, vel.y, nz * assistSpeed);
		}
	}

	private ExecState handleBreakStep(ServerLevel level, MoveStep step) {
		BlockPos target = resolveNextBreakTarget(level, step);
		if (target == null) {
			clearBreakState();
			return ExecState.COMPLETED;
		}
		return breakSingleTarget(level, target, false);
	}

	private ExecState breakSingleTarget(ServerLevel level, BlockPos target, boolean lookOffsetForward) {
		if (level.getBlockState(target).getCollisionShape(level, target).isEmpty()) {
			if (target.equals(activeBreakPos)) {
				clearBreakState();
			}
			return ExecState.COMPLETED;
		}
		if (!target.equals(activeBreakPos)) {
			clearBreakState();
			activeBreakPos = target;
			breakProgress = 0.0f;
			companion.inventory().equipBestToolFor(companion, level.getBlockState(target));
		}
		float perTick = companion.asView().destroyProgressPerTick(target.getX(), target.getY(), target.getZ());
		if (perTick <= 0.0f) {
			clearBreakState();
			clearPath();
			return ExecState.NEEDS_REPLAN;
		}
		if (lookOffsetForward) {
			double yawRad = Math.toRadians(companion.getYHeadRot());
			companion.brain().gaze().request(
					GazeController.Priority.BLOCK_BREAK,
					target.getX() + 0.5 - Math.sin(yawRad) * 0.30,
					target.getY() + 0.90,
					target.getZ() + 0.5 + Math.cos(yawRad) * 0.30,
					2L,
					level.getGameTime());
		} else {
			companion.brain().gaze().request(
					GazeController.Priority.BLOCK_BREAK,
					target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5,
					2L,
					level.getGameTime());
		}
		companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		breakProgress += perTick;
		if (breakProgress >= 1.0f) {
			level.destroyBlockProgress(companion.getId(), target, -1);
			CompanionWorldOps.breakBlockWithDrops(companion, level, target);
			scaffolds.remove(target);
			CompanionWorldOps.pickupNearbyItems(companion, level, 3.2, false);
			activeBreakPos = null;
			breakProgress = 0.0f;
			stepStartedTick = level.getGameTime();
			return ExecState.EXECUTING;
		}
		int stage = Math.min(9, Math.max(0, (int) (breakProgress * 10.0f)));
		level.destroyBlockProgress(companion.getId(), target, stage);
		return ExecState.EXECUTING;
	}

	private static boolean isAnyPlayerStandingOn(ServerLevel level, BlockPos blockPos) {
		AABB topBox = new AABB(blockPos).expandTowards(0.0, 1.0, 0.0);
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.getBoundingBox().intersects(topBox)) {
				return true;
			}
		}
		return false;
	}

	private BlockPos resolveNextBreakTarget(ServerLevel level, MoveStep step) {
		if (step.interactPos() != null) {
			BlockPos p1 = toBlockPos(step.interactPos());
			if (!level.getBlockState(p1).getCollisionShape(level, p1).isEmpty()) {
				return p1;
			}
		}
		if (step.secondaryPos() != null) {
			BlockPos p2 = toBlockPos(step.secondaryPos());
			if (!level.getBlockState(p2).getCollisionShape(level, p2).isEmpty()) {
				return p2;
			}
		}
		return null;
	}

	private void openWoodenDoor(ServerLevel level, BlockPos doorPos, long now) {
		BlockState state = level.getBlockState(doorPos);
		if (state.getBlock() instanceof DoorBlock door && door.type().canOpenByHand() && !door.isOpen(state)) {
			door.setOpen(companion, level, state, doorPos, true);
			companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			registerPendingClose(new PendingClose(doorPos, doorPos, CloseKind.WOODEN_DOOR, now));
		}
	}

	private void openFenceGate(ServerLevel level, BlockPos gatePos, long now) {
		BlockState state = level.getBlockState(gatePos);
		if (state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN)) {
			level.setBlock(gatePos, state.setValue(FenceGateBlock.OPEN, true), Block.UPDATE_ALL);
			level.gameEvent(companion, GameEvent.BLOCK_OPEN, gatePos);
			companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			registerPendingClose(new PendingClose(gatePos, gatePos, CloseKind.FENCE_GATE, now));
		}
	}

	private void activateRedstoneForDoor(ServerLevel level, BlockPos actPos, BlockPos doorPos, long now) {
		BlockState state = level.getBlockState(actPos);
		if (state.getBlock() instanceof ButtonBlock button) {
			if (!state.getValue(ButtonBlock.POWERED)) {
				button.press(state, level, actPos, null);
				companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			}
		} else if (state.getBlock() instanceof LeverBlock lever) {
			if (!state.getValue(LeverBlock.POWERED)) {
				lever.pull(state, level, actPos, null);
				companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
				registerPendingClose(new PendingClose(actPos, doorPos, CloseKind.LEVER, now));
			}
		}
	}

	private boolean isActionPending(ServerLevel level, MoveStep step) {
		return switch (step.kind()) {
			case BREAK_WALK -> resolveNextBreakTarget(level, step) != null;
			case DESCEND_BREAK -> step.interactPos() != null
					&& !level.getBlockState(toBlockPos(step.interactPos()))
							.getCollisionShape(level, toBlockPos(step.interactPos())).isEmpty();
			case PILLAR_UP -> (step.secondaryPos() != null
					&& !level.getBlockState(toBlockPos(step.secondaryPos()))
							.getCollisionShape(level, toBlockPos(step.secondaryPos())).isEmpty())
					|| (step.interactPos() != null
							&& level.getBlockState(toBlockPos(step.interactPos()))
									.getCollisionShape(level, toBlockPos(step.interactPos())).isEmpty());
			case PLACE_BRIDGE -> step.interactPos() != null
					&& level.getBlockState(toBlockPos(step.interactPos()))
							.getCollisionShape(level, toBlockPos(step.interactPos())).isEmpty();
			case OPEN_DOOR -> step.interactPos() != null && !isDoorOpen(level, toBlockPos(step.interactPos()));
			case OPEN_GATE -> step.interactPos() != null && !isGateOpen(level, toBlockPos(step.interactPos()));
			case ACTIVATE_DOOR -> step.secondaryPos() != null && !isDoorOpen(level, toBlockPos(step.secondaryPos()));
			default -> false;
		};
	}

	private boolean isDoorOpen(ServerLevel level, BlockPos doorPos) {
		BlockState st = level.getBlockState(doorPos);
		return !(st.getBlock() instanceof DoorBlock door) || door.isOpen(st);
	}

	private boolean isGateOpen(ServerLevel level, BlockPos gatePos) {
		BlockState st = level.getBlockState(gatePos);
		return !(st.getBlock() instanceof FenceGateBlock) || st.getValue(FenceGateBlock.OPEN);
	}

	private boolean placeBlockFromBag(ServerLevel level, BlockPos pos, long gameTime) {
		Optional<BlockState> blockOpt = companion.inventory().consumePlaceableBlock(companion);
		if (blockOpt.isEmpty()) {
			return false;
		}
		BlockState placed = blockOpt.get();
		level.setBlock(pos, placed, Block.UPDATE_ALL);
		level.playSound(null, pos, placed.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8f, 1.0f);
		companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		scaffolds.recordPlaced(pos, gameTime);
		return true;
	}

	private void registerPendingClose(PendingClose entry) {
		for (int i = 0; i < pendingCloses.size(); i++) {
			if (pendingCloses.get(i).actionPos().equals(entry.actionPos())) {
				return;
			}
		}
		pendingCloses.add(entry);
	}

	private void tickPendingCloses(ServerLevel level, long now) {
		if (pendingCloses.isEmpty()) {
			return;
		}
		Iterator<PendingClose> it = pendingCloses.iterator();
		while (it.hasNext()) {
			PendingClose pc = it.next();
			long age = now - pc.openedAtTick();
			if (age < 8L) {
				continue;
			}
			Vec3 clearCenter = Vec3.atCenterOf(pc.clearancePos());
			double dx = companion.getX() - clearCenter.x;
			double dz = companion.getZ() - clearCenter.z;
			boolean clearOfDoorway = (dx * dx + dz * dz) >= CLOSE_CLEAR_DIST_SQ;
			if (!clearOfDoorway && age < CLOSE_SAFETY_TIMEOUT_TICKS) {
				continue;
			}
			closeNow(level, pc);
			it.remove();
		}
	}

	private void closeNow(ServerLevel level, PendingClose pc) {
		BlockState state = level.getBlockState(pc.actionPos());
		switch (pc.kind()) {
			case WOODEN_DOOR -> {
				if (state.getBlock() instanceof DoorBlock door && door.isOpen(state)) {
					door.setOpen(companion, level, state, pc.actionPos(), false);
				}
			}
			case FENCE_GATE -> {
				if (state.getBlock() instanceof FenceGateBlock && state.getValue(FenceGateBlock.OPEN)) {
					level.setBlock(pc.actionPos(), state.setValue(FenceGateBlock.OPEN, false), Block.UPDATE_ALL);
					level.gameEvent(companion, GameEvent.BLOCK_CLOSE, pc.actionPos());
				}
			}
			case LEVER -> {
				if (state.getBlock() instanceof LeverBlock lever && state.getValue(LeverBlock.POWERED)) {
					lever.pull(state, level, pc.actionPos(), null);
				}
			}
		}
	}

	private void advanceStep(long now) {
		stepIndex++;
		stepStartedTick = now;
		jumpTriggered = false;
	}

	private void clearBreakState() {
		if (activeBreakPos != null && companion.level() instanceof ServerLevel level) {
			level.destroyBlockProgress(companion.getId(), activeBreakPos, -1);
		}
		activeBreakPos = null;
		breakProgress = 0.0f;
	}

	private static BlockPos toBlockPos(BlockPos3i p) {
		return new BlockPos(p.x(), p.y(), p.z());
	}

	private static double clamp(double v, double min, double max) {
		return Math.max(min, Math.min(max, v));
	}
}
