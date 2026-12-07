package com.soulmate.core.pathing;

import com.soulmate.api.pathing.MoveStep;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.BiPredicate;

/**
 * 20 Hz locomotion handler for pure movement steps: WALK, DIAGONAL, DROP_DOWN, STEP_UP, JUMP_GAP, SWIM, and CLIMB.
 * Applies smooth acceleration, arrival deceleration, sharp-corner braking, and safe flat-ground LOS string-pulling
 * so movement feels fast, direct, and human rather than grid-bound.
 */
public final class TravelStepHandler {
	private static final double ACCEL_PER_TICK = 0.048;
	private static final double DECEL_PER_TICK = 0.075;
	private static final double START_SPEED_FLOOR = 0.68;
	// Mob MoveControl squares speed (s^2 via Mob.setSpeed -> setZza): at MOVEMENT_SPEED=0.28,
	// 1.30 yields ~5.83 blocks/s (smoothly catches up to a 5.61 b/s sprinting player without vanilla sprint-jump spikes).
	private static final double MAX_SPEED_MODIFIER = 1.30;
	private static final double STEP_UP_MAX_SPEED = 1.04;
	private static final int STRING_PULL_MAX_LOOKAHEAD = 4;

	private final CompanionEntity companion;
	private final CompanionSwimController swimController;
	private final BlockPos.MutableBlockPos losCursor = new BlockPos.MutableBlockPos();
	private boolean jumpTriggered = false;
	private double smoothedSpeed = 0.0;

	TravelStepHandler(CompanionEntity companion, CompanionSwimController swimController) {
		this.companion = companion;
		this.swimController = swimController;
	}

	void resetForStep() {
		jumpTriggered = false;
	}

	void resetMotion() {
		jumpTriggered = false;
		smoothedSpeed = 0.0;
		companion.setSprinting(false);
		swimController.resetPathState();
	}

	void execute(ServerLevel level, MoveStep step, List<MoveStep> steps, int stepIndex, double moveSpeed) {
		double tx = step.x() + 0.5;
		double ty = step.y();
		double tz = step.z() + 0.5;
		double effectiveSpeed = computeSmoothedSpeed(step, steps, stepIndex, tx, tz, Math.min(moveSpeed, MAX_SPEED_MODIFIER));
		if (companion.isSprinting()) {
			companion.setSprinting(false);
		}

		switch (step.kind()) {
			case WALK, DIAGONAL, DROP_DOWN -> executeFlatOrDrop(level, step, steps, stepIndex, tx, ty, tz, effectiveSpeed);
			case STEP_UP -> steerStepUp(steps, stepIndex, tx, ty, tz, Math.min(effectiveSpeed, STEP_UP_MAX_SPEED));
			case JUMP_GAP -> executeJumpGap(steps, stepIndex, tx, ty, tz, Math.min(moveSpeed, MAX_SPEED_MODIFIER));
			case SWIM -> swimController.executeSwimStep(level, step, steps, stepIndex, effectiveSpeed);
			case CLIMB -> {
				double dx = tx - companion.getX();
				double dz = tz - companion.getZ();
				double vy = ty > companion.getY() ? 0.22 : -0.18;
				companion.setDeltaMovement(clamp(dx * 0.25, -0.18, 0.18), vy, clamp(dz * 0.25, -0.18, 0.18));
			}
			default -> companion.getMoveControl().setWantedPosition(tx, ty, tz, effectiveSpeed);
		}
	}

	private double computeSmoothedSpeed(
			MoveStep step, List<MoveStep> steps, int stepIndex, double tx, double tz, double requestedSpeed) {
		double desired = requestedSpeed;
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double horizDist = Math.hypot(dx, dz);

		// 1. Gentle arrival ease-out over the last 1-2 waypoints so the companion slows down smoothly instead of slamming to a halt
		int remaining = steps.size() - 1 - stepIndex;
		if (remaining <= 1 && (step.kind() == MoveStep.Kind.WALK || step.kind() == MoveStep.Kind.DIAGONAL)) {
			MoveStep last = steps.get(steps.size() - 1);
			double endDist = Math.hypot((last.x() + 0.5) - companion.getX(), (last.z() + 0.5) - companion.getZ());
			if (endDist < 2.8) {
				double factor = 0.58 + 0.42 * clamp(endDist / 2.8, 0.0, 1.0);
				desired = Math.min(desired, requestedSpeed * factor);
			}
		}

		// 2. Corner braking: slightly ease speed on sharp turns (>50 deg) so turns look natural and never orbit waypoints
		if (horizDist > 0.35 && companion.onGround()
				&& (step.kind() == MoveStep.Kind.WALK || step.kind() == MoveStep.Kind.DIAGONAL)) {
			float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
			float yawDelta = Math.abs(Mth.wrapDegrees(targetYaw - companion.getYRot()));
			if (yawDelta > 50.0f) {
				double turnFactor = yawDelta > 110.0f ? 0.62 : 0.78;
				desired = Math.min(desired, requestedSpeed * turnFactor);
			}
		}

		// 3. Smooth acceleration / deceleration ramp (avoids instant 0 -> full-sprint snaps)
		if (smoothedSpeed <= 0.01) {
			smoothedSpeed = Math.min(desired, START_SPEED_FLOOR);
		} else if (smoothedSpeed < desired) {
			smoothedSpeed = Math.min(desired, smoothedSpeed + ACCEL_PER_TICK);
		} else {
			smoothedSpeed = Math.max(desired, smoothedSpeed - DECEL_PER_TICK);
		}
		return smoothedSpeed;
	}

	private void executeFlatOrDrop(
			ServerLevel level,
			MoveStep step, List<MoveStep> steps, int stepIndex,
			double tx, double ty, double tz, double moveSpeed) {
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double hSq = dx * dx + dz * dz;
		if (step.kind() == MoveStep.Kind.DROP_DOWN && !companion.onGround()
				&& companion.getY() > ty + 0.25 && hSq <= 0.65 * 0.65) {
			if (stepIndex + 1 < steps.size()) {
				MoveStep next = steps.get(stepIndex + 1);
				companion.getMoveControl().setWantedPosition(
						next.x() + 0.5, next.y(), next.z() + 0.5, moveSpeed * 0.75);
			}
			return;
		}
		double steerX = tx, steerZ = tz;
		if (step.kind() != MoveStep.Kind.DROP_DOWN && companion.onGround() && stepIndex + 1 < steps.size()) {
			int flatY = step.y();
			int pullIdx = findFlatStringPullIndex(
					steps, stepIndex, companion.getX(), companion.getZ(), flatY,
					(bx, bz) -> isSafelyWalkableFlatCell(level, bx, flatY, bz));
			if (pullIdx > stepIndex) {
				MoveStep pulled = steps.get(pullIdx);
				steerX = pulled.x() + 0.5;
				steerZ = pulled.z() + 0.5;
			}
		}
		companion.getMoveControl().setWantedPosition(steerX, ty, steerZ, moveSpeed);
	}

	/**
	 * Pure-Java flat-ground LOS string-pulling: finds the furthest flat WALK/DIAGONAL waypoint (up to 4 steps ahead)
	 * on the same Y level whose direct line from {@code (curX, curZ)} stays strictly inside walkable cells with solid floor.
	 */
	public static int findFlatStringPullIndex(
			List<MoveStep> steps,
			int stepIndex,
			double curX,
			double curZ,
			int flatY,
			BiPredicate<Integer, Integer> isWalkableFlatCell) {
		int maxIdx = Math.min(steps.size() - 1, stepIndex + STRING_PULL_MAX_LOOKAHEAD);
		int furthestFlat = stepIndex;
		for (int i = stepIndex + 1; i <= maxIdx; i++) {
			MoveStep candidate = steps.get(i);
			if ((candidate.kind() != MoveStep.Kind.WALK && candidate.kind() != MoveStep.Kind.DIAGONAL)
					|| candidate.y() != flatY) {
				break;
			}
			furthestFlat = i;
		}
		for (int idx = furthestFlat; idx > stepIndex; idx--) {
			MoveStep target = steps.get(idx);
			if (hasFlatWalkableLine(curX, curZ, target.x() + 0.5, target.z() + 0.5, isWalkableFlatCell)) {
				return idx;
			}
		}
		return stepIndex;
	}

	private static boolean hasFlatWalkableLine(
			double x0, double z0, double x1, double z1, BiPredicate<Integer, Integer> isWalkableFlatCell) {
		double dx = x1 - x0;
		double dz = z1 - z0;
		double len = Math.hypot(dx, dz);
		if (len < 0.25) {
			return true;
		}
		int samples = Math.max(3, (int) Math.ceil(len * 3.0));
		// Check slight left/right body margin (0.28 blocks) so we never clip corners or step off edges
		double perpX = (-dz / len) * 0.28;
		double perpZ = (dx / len) * 0.28;
		for (int s = 1; s <= samples; s++) {
			double t = (double) s / samples;
			double px = x0 + dx * t;
			double pz = z0 + dz * t;
			if (!isWalkableFlatCell.test(Mth.floor(px), Mth.floor(pz))
					|| !isWalkableFlatCell.test(Mth.floor(px + perpX), Mth.floor(pz + perpZ))
					|| !isWalkableFlatCell.test(Mth.floor(px - perpX), Mth.floor(pz - perpZ))) {
				return false;
			}
		}
		return true;
	}

	private boolean isSafelyWalkableFlatCell(ServerLevel level, int x, int y, int z) {
		if (!level.getBlockState(losCursor.set(x, y, z)).getCollisionShape(level, losCursor).isEmpty()) {
			return false;
		}
		if (!level.getFluidState(losCursor).isEmpty()) {
			return false;
		}
		if (!level.getBlockState(losCursor.set(x, y + 1, z)).getCollisionShape(level, losCursor).isEmpty()) {
			return false;
		}
		return !level.getBlockState(losCursor.set(x, y - 1, z)).getCollisionShape(level, losCursor).isEmpty();
	}

	void steerStepUp(double tx, double ty, double tz, double moveSpeed) {
		steerStepUp(List.of(), 0, tx, ty, tz, moveSpeed);
	}

	private void steerStepUp(List<MoveStep> steps, int stepIndex, double tx, double ty, double tz, double moveSpeed) {
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double horizDist = Math.hypot(dx, dz);

		// Never aim MoveControl backward at a passed landing center while still airborne (prevents mid-jump spin)
		if (!companion.onGround() && horizDist <= 0.65) {
			steerForwardInAir(steps, stepIndex, tx, ty, tz, moveSpeed * 0.70);
		} else {
			companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		}

		if (companion.onGround() && companion.getY() < ty - 0.1) {
			if (horizDist <= 0.98) {
				companion.getJumpControl().jump();
			}
		} else if (!companion.onGround() && companion.getY() >= ty - 0.02 && horizDist > 0.18) {
			nudgeHorizontallyIfStalled(tx, tz, 0.09, 0.14);
		}
	}

	private void executeJumpGap(List<MoveStep> steps, int stepIndex, double tx, double ty, double tz, double moveSpeed) {
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double dist = Math.sqrt(dx * dx + dz * dz);

		// Once airborne near/past the landing block center, steer smoothly toward the next waypoint instead of spinning back
		if (!companion.onGround() && dist <= 0.75) {
			steerForwardInAir(steps, stepIndex, tx, ty, tz, moveSpeed * 0.72);
		} else {
			companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		}

		boolean readyNarrow = dist <= 1.85 && dist >= 0.80;
		boolean readyWide = dist >= 2.20 && dist <= 2.75;
		if (!jumpTriggered && companion.onGround() && (readyNarrow || readyWide)) {
			double horizBoost = readyWide ? 0.35 : 0.25;
			double upBoost = readyWide ? 0.45 : 0.43;
			jumpTriggered = true;
			companion.getJumpControl().jump();
			companion.setDeltaMovement(
					(dx / dist) * horizBoost,
					Math.max(companion.getDeltaMovement().y, upBoost),
					(dz / dist) * horizBoost);
		}
	}

	private void steerForwardInAir(
			List<MoveStep> steps, int stepIndex, double fallbackX, double fallbackY, double fallbackZ, double speed) {
		if (stepIndex + 1 < steps.size()) {
			MoveStep next = steps.get(stepIndex + 1);
			companion.getMoveControl().setWantedPosition(
					next.x() + 0.5, next.y(), next.z() + 0.5, speed);
			return;
		}
		// Final step: project slightly forward along current velocity so MoveControl never snaps 180 deg backward
		Vec3 vel = companion.getDeltaMovement();
		double vh = Math.hypot(vel.x, vel.z);
		if (vh > 0.04) {
			companion.getMoveControl().setWantedPosition(
					companion.getX() + (vel.x / vh) * 0.6,
					fallbackY,
					companion.getZ() + (vel.z / vh) * 0.6,
					speed * 0.6);
		} else {
			companion.getMoveControl().setWantedPosition(fallbackX, fallbackY, fallbackZ, speed * 0.5);
		}
	}

	private void nudgeHorizontallyIfStalled(double tx, double tz, double stallThreshold, double assistSpeed) {
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double horizDist = Math.hypot(dx, dz);
		if (horizDist <= 0.12) {
			return;
		}
		double nx = dx / horizDist, nz = dz / horizDist;
		Vec3 vel = companion.getDeltaMovement();
		if (vel.x * nx + vel.z * nz < stallThreshold) {
			companion.setDeltaMovement(nx * assistSpeed, vel.y, nz * assistSpeed);
		}
	}

	static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
	}
}
