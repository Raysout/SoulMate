package com.soulmate.core.pathing;

import com.soulmate.api.pathing.MoveStep;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 20 Hz locomotion handler for pure movement steps: WALK, DIAGONAL, DROP_DOWN, STEP_UP, JUMP_GAP, SWIM, and CLIMB.
 */
final class TravelStepHandler {
	private final CompanionEntity companion;
	private boolean jumpTriggered = false;

	TravelStepHandler(CompanionEntity companion) {
		this.companion = companion;
	}

	void resetForStep() {
		jumpTriggered = false;
	}

	void execute(MoveStep step, List<MoveStep> steps, int stepIndex, double moveSpeed) {
		double tx = step.x() + 0.5;
		double ty = step.y();
		double tz = step.z() + 0.5;

		switch (step.kind()) {
			case WALK, DIAGONAL, DROP_DOWN -> executeFlatOrDrop(step, steps, stepIndex, tx, ty, tz, moveSpeed);
			case STEP_UP -> steerStepUp(tx, ty, tz, moveSpeed);
			case JUMP_GAP -> executeJumpGap(tx, ty, tz, moveSpeed);
			case SWIM -> executeSwim(tx, ty, tz, moveSpeed);
			case CLIMB -> {
				double dx = tx - companion.getX();
				double dz = tz - companion.getZ();
				double vy = ty > companion.getY() ? 0.22 : -0.18;
				companion.setDeltaMovement(clamp(dx * 0.25, -0.18, 0.18), vy, clamp(dz * 0.25, -0.18, 0.18));
			}
			default -> companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		}
	}

	private void executeFlatOrDrop(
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
		if (step.kind() != MoveStep.Kind.DROP_DOWN && stepIndex + 1 < steps.size()) {
			MoveStep next = steps.get(stepIndex + 1);
			if ((next.kind() == MoveStep.Kind.WALK || next.kind() == MoveStep.Kind.DIAGONAL)
					&& next.y() == step.y() && hSq <= 0.75 * 0.75) {
				steerX = (tx + (next.x() + 0.5)) * 0.5;
				steerZ = (tz + (next.z() + 0.5)) * 0.5;
			}
		}
		companion.getMoveControl().setWantedPosition(steerX, ty, steerZ, moveSpeed);
	}

	void steerStepUp(double tx, double ty, double tz, double moveSpeed) {
		companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double horizDist = Math.hypot(dx, dz);
		if (companion.onGround() && companion.getY() < ty - 0.1) {
			if (horizDist <= 0.98) {
				companion.getJumpControl().jump();
			}
		} else if (!companion.onGround() && companion.getY() >= ty - 0.02 && horizDist > 0.12) {
			nudgeHorizontallyIfStalled(tx, tz, 0.09, 0.14);
		}
	}

	private void executeJumpGap(double tx, double ty, double tz, double moveSpeed) {
		companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed * 1.15);
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double dist = Math.sqrt(dx * dx + dz * dz);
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

	private void executeSwim(double tx, double ty, double tz, double moveSpeed) {
		companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		if (companion.isInWater() || (companion.onGround() && companion.getY() < ty - 0.1)) {
			companion.getJumpControl().jump();
		}
		if (ty > companion.getY() + 0.20 && companion.getY() >= ty - 0.05) {
			nudgeHorizontallyIfStalled(tx, tz, 0.09, 0.15);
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
