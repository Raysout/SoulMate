package com.soulmate.core.pathing;

import com.soulmate.api.pathing.MoveStep;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Modern player-style horizontal swimming &amp; oxygen management controller.
 * <p>
 * When entering water &ge; 2 blocks deep, the companion dives ~1 block below the surface (oriented above solid
 * riverbed blocks), transitions into {@link Pose#SWIMMING} with smooth 3D underwater glide and body pitch,
 * monitors air supply with hysteresis (resurfaces at &le; 30% air, waits at surface until &ge; 95% air),
 * and climbs cleanly out onto dry shores without cork-bobbing.
 */
public final class CompanionSwimController {
	public static final int LOW_AIR_THRESHOLD = 90;        // 30% of vanilla 300 ticks (~3 bubbles)
	public static final int RECOVERED_AIR_THRESHOLD = 285; // 95% of vanilla 300 ticks (~9.5 bubbles)

	private static final double SWIM_BASE_HORIZ_SPEED = 0.22; // ~4.4 b/s smooth horizontal glide
	private static final double SWIM_MIN_HORIZ_SPEED = 0.16;
	private static final double SWIM_MAX_HORIZ_SPEED = 0.25;
	private static final double SWIM_VERT_SPEED = 0.15;
	private static final double SURFACE_RISE_SPEED = 0.17;
	private static final double SHORE_EXIT_LAUNCH_VY = 0.36;
	private static final double SHORE_EXIT_AIR_ASSIST_VY = 0.28;
	private static final float MAX_SWIM_TURN_DEG = 18.0f;

	private final CompanionEntity companion;
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

	private boolean resurfacingForAir = false;
	private boolean horizontalSwimActive = false;
	private boolean stepDrivenThisTick = false;

	private int measuredSurfaceY;
	private int measuredFloorY;
	private int measuredDepth;

	public CompanionSwimController(CompanionEntity companion) {
		this.companion = companion;
	}

	public boolean isResurfacingForAir() {
		return resurfacingForAir;
	}

	public boolean isHorizontalSwimActive() {
		return horizontalSwimActive;
	}

	/**
	 * Pure hysteresis helper exposed for unit testing oxygen thresholds.
	 */
	public static boolean nextResurfacingState(boolean currentlyResurfacing, boolean inWater, int airSupply, int maxAirSupply) {
		if (!inWater) {
			return false;
		}
		int recovered = Math.min(Math.max(1, maxAirSupply), RECOVERED_AIR_THRESHOLD);
		if (airSupply <= LOW_AIR_THRESHOLD) {
			return true;
		}
		if (currentlyResurfacing && airSupply >= recovered) {
			return false;
		}
		return currentlyResurfacing;
	}

	public void resetPathState() {
		stepDrivenThisTick = false;
		if (!companion.isInWater()) {
			resurfacingForAir = false;
			setHorizontalSwim(null, false);
		}
	}

	/**
	 * Executes one 20 Hz tick of a {@link MoveStep.Kind#SWIM} waypoint.
	 */
	public void executeSwimStep(
			ServerLevel level,
			MoveStep step,
			List<MoveStep> steps,
			int stepIndex,
			double moveSpeed) {
		stepDrivenThisTick = true;
		updateAirState();

		double tx = step.x() + 0.5;
		double ty = step.y();
		double tz = step.z() + 0.5;
		double dx = tx - companion.getX();
		double dz = tz - companion.getZ();
		double horizDist = Math.hypot(dx, dz);
		boolean destInWater = isWaterAt(level, step.x(), step.y(), step.z());

		// Not in water right now: could be either stepping off land into water OR mid-air clearing the top lip of a shore bank!
		if (!companion.isInWater()) {
			setHorizontalSwim(level, false);
			if (!destInWater && !companion.onGround() && horizDist <= 1.65) {
				// Crucial: water surface is y+0.888 while bank top is y+1.0. During the last ~0.12 blocks of a shore hop,
				// isInWater() flips false mid-air — keep propelling upward/forward until feet land cleanly on top of the bank!
				steerShoreExitMidAir(tx, ty, tz, dx, dz, horizDist, moveSpeed);
			} else {
				companion.getMoveControl().setWantedPosition(tx, ty, tz, Math.min(moveSpeed, 1.02));
			}
			return;
		}

		measureWaterColumn(level, companion.getBlockX(), companion.getBlockY(), companion.getBlockZ());

		// 1. Oxygen priority: surface cleanly and wait until oxygen refills before diving again
		if (resurfacingForAir) {
			steerResurfaceForAir(level);
			return;
		}

		// 2. Shore exit: destination block is dry land above water surface
		boolean isShoreExit = !destInWater && step.y() > measuredSurfaceY;
		if (isShoreExit && horizDist <= 1.65) {
			steerShoreExit(level, tx, ty, tz, dx, dz, horizDist, moveSpeed);
			return;
		}

		// 3. Shallow water (1 block deep): wade upright smoothly without diving or cork-bobbing
		if (measuredDepth <= 1) {
			setHorizontalSwim(level, false);
			companion.getMoveControl().setWantedPosition(tx, ty, tz, Math.min(moveSpeed * 0.92, 1.02));
			return;
		}

		// 4. Deep water (>= 2 blocks): dive ~1 block under surface (above riverbed floor) & swim horizontally!
		double steerX = tx;
		double steerZ = tz;
		if (stepIndex + 1 < steps.size() && horizDist < 0.85) {
			MoveStep next = steps.get(stepIndex + 1);
			if (next.kind() == MoveStep.Kind.SWIM && isWaterAt(level, next.x(), next.y(), next.z())) {
				steerX = (tx + (next.x() + 0.5)) * 0.5;
				steerZ = (tz + (next.z() + 0.5)) * 0.5;
			}
		}

		// Orient depth using water surface & riverbed floor blocks
		double minSafeY = measuredFloorY + 0.35;
		double desiredY = step.y() >= measuredSurfaceY
				? Math.max(minSafeY, measuredSurfaceY - 0.60)
				: Math.max(minSafeY, ty + 0.15);

		setHorizontalSwim(level, true);
		steerHorizontalSwim(steerX, desiredY, steerZ, moveSpeed);
	}

	/**
	 * Passive 20 Hz tick called from {@link com.soulmate.core.brain.CompanionBrain} after locomotion.
	 * Keeps oxygen safe and treads water calmly when idle in water, and cleanly resets pose on land.
	 */
	public void tickPassive(ServerLevel level) {
		updateAirState();

		if (!companion.isInWater()) {
			stepDrivenThisTick = false;
			if (horizontalSwimActive || companion.isSwimming() || companion.getPose() == Pose.SWIMMING) {
				setHorizontalSwim(level, false);
			}
			return;
		}

		if (stepDrivenThisTick) {
			stepDrivenThisTick = false;
			return;
		}

		// In water, but no active SWIM step (e.g. idle in lake or waiting on A*): tread calmly at surface
		measureWaterColumn(level, companion.getBlockX(), companion.getBlockY(), companion.getBlockZ());
		setHorizontalSwim(level, false);

		if (resurfacingForAir) {
			steerResurfaceForAir(level);
			return;
		}

		if (measuredDepth >= 2) {
			double treadY = measuredSurfaceY - 0.10;
			double dy = treadY - companion.getY();
			Vec3 vel = companion.getDeltaMovement();
			double vy = companion.isEyeInFluid(FluidTags.WATER) || dy > 0.15
					? Mth.clamp(dy * 0.24, 0.03, SURFACE_RISE_SPEED)
					: Mth.clamp(dy * 0.15, -0.04, 0.06);
			companion.setDeltaMovement(vel.x * 0.78, Mth.lerp(0.35, vel.y, vy), vel.z * 0.78);
		}
	}

	private void steerResurfaceForAir(ServerLevel level) {
		setHorizontalSwim(level, false);
		double targetSurfaceY = measuredSurfaceY + 0.18;
		double dy = targetSurfaceY - companion.getY();
		double targetVy = companion.isEyeInFluid(FluidTags.WATER)
				? SURFACE_RISE_SPEED
				: Mth.clamp(dy * 0.22, -0.03, SURFACE_RISE_SPEED);
		Vec3 vel = companion.getDeltaMovement();
		companion.setDeltaMovement(vel.x * 0.72, Mth.lerp(0.40, vel.y, targetVy), vel.z * 0.72);
		companion.setXRot(Mth.lerp(0.25f, companion.getXRot(), -12.0f));
	}

	private void steerShoreExit(
			ServerLevel level,
			double tx, double ty, double tz,
			double dx, double dz, double horizDist,
			double moveSpeed) {
		setHorizontalSwim(level, false);
		companion.getMoveControl().setWantedPosition(tx, ty, tz, Math.min(moveSpeed, 1.04));
		Vec3 vel = companion.getDeltaMovement();
		double nx = horizDist > 0.05 ? dx / horizDist : 0.0;
		double nz = horizDist > 0.05 ? dz / horizDist : 0.0;
		// Strong enough upward hop (0.36) to clear the 0.12-block lip above water surface (y+0.888 -> y+1.0)
		double vy = companion.getY() < ty + 0.05 ? Math.max(vel.y, SHORE_EXIT_LAUNCH_VY) : vel.y;
		double vx = companion.getY() >= ty - 0.12 ? nx * 0.20 : Mth.lerp(0.40, vel.x, nx * 0.16);
		double vz = companion.getY() >= ty - 0.12 ? nz * 0.20 : Mth.lerp(0.40, vel.z, nz * 0.16);
		companion.setDeltaMovement(vx, vy, vz);
		steerYawAndPitch(dx, ty - companion.getY(), dz, horizDist);
	}

	private void steerShoreExitMidAir(
			double tx, double ty, double tz,
			double dx, double dz, double horizDist,
			double moveSpeed) {
		companion.getMoveControl().setWantedPosition(tx, ty, tz, Math.min(moveSpeed, 1.04));
		Vec3 vel = companion.getDeltaMovement();
		double nx = horizDist > 0.05 ? dx / horizDist : 0.0;
		double nz = horizDist > 0.05 ? dz / horizDist : 0.0;
		double vy = vel.y;
		if (companion.getY() < ty - 0.02 && (companion.horizontalCollision || vel.y < 0.08)) {
			vy = Math.max(vel.y, SHORE_EXIT_AIR_ASSIST_VY);
		}
		double vx = companion.getY() >= ty - 0.08 ? nx * 0.20 : Mth.lerp(0.40, vel.x, nx * 0.15);
		double vz = companion.getY() >= ty - 0.08 ? nz * 0.20 : Mth.lerp(0.40, vel.z, nz * 0.15);
		companion.setDeltaMovement(vx, vy, vz);
		steerYawAndPitch(dx, ty - companion.getY(), dz, horizDist);
	}

	private void steerHorizontalSwim(double steerX, double desiredY, double steerZ, double moveSpeed) {
		double dx = steerX - companion.getX();
		double dy = desiredY - companion.getY();
		double dz = steerZ - companion.getZ();
		double horizDist = Math.hypot(dx, dz);

		double targetHorizSpeed = Mth.clamp(
				SWIM_BASE_HORIZ_SPEED * (moveSpeed / 1.06),
				SWIM_MIN_HORIZ_SPEED,
				SWIM_MAX_HORIZ_SPEED);
		double nx = horizDist > 0.06 ? dx / horizDist : 0.0;
		double nz = horizDist > 0.06 ? dz / horizDist : 0.0;
		double targetVx = nx * targetHorizSpeed;
		double targetVz = nz * targetHorizSpeed;
		double targetVy = Mth.clamp(dy * 0.24, -SWIM_VERT_SPEED, SWIM_VERT_SPEED);

		Vec3 vel = companion.getDeltaMovement();
		double newVx = Mth.lerp(0.35, vel.x, targetVx);
		double newVy = Mth.lerp(0.42, vel.y, targetVy);
		double newVz = Mth.lerp(0.35, vel.z, targetVz);
		companion.setDeltaMovement(newVx, newVy, newVz);

		steerYawAndPitch(dx, dy, dz, horizDist);
	}

	private void steerYawAndPitch(double dx, double dy, double dz, double horizDist) {
		if (horizDist > 0.08) {
			float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
			float nextYaw = rotateToward(companion.getYRot(), targetYaw, MAX_SWIM_TURN_DEG);
			companion.setYRot(nextYaw);
			companion.yBodyRot = nextYaw;
			companion.yHeadRot = nextYaw;
		}
		float targetPitch = horizDist > 0.08
				? Mth.clamp((float) (-Mth.atan2(dy, horizDist) * (180.0 / Math.PI)), -32.0f, 32.0f)
				: (dy > 0.1 ? -25.0f : (dy < -0.1 ? 25.0f : 0.0f));
		companion.setXRot(Mth.lerp(0.28f, companion.getXRot(), targetPitch));
	}

	private void setHorizontalSwim(ServerLevel level, boolean active) {
		if (active) {
			horizontalSwimActive = true;
			if (!companion.isSwimming()) {
				companion.setSwimming(true);
			}
			if (companion.getPose() != Pose.SWIMMING) {
				companion.setPose(Pose.SWIMMING);
			}
			return;
		}
		horizontalSwimActive = false;
		if (companion.isSwimming()) {
			companion.setSwimming(false);
		}
		if (companion.getPose() == Pose.SWIMMING && (level == null || canStandUp(level))) {
			companion.setPose(Pose.STANDING);
		}
	}

	private boolean canStandUp(ServerLevel level) {
		EntityDimensions standing = companion.getDimensions(Pose.STANDING);
		AABB standingBox = standing.makeBoundingBox(companion.position());
		return level.noCollision(companion, standingBox);
	}

	private void updateAirState() {
		resurfacingForAir = nextResurfacingState(
				resurfacingForAir,
				companion.isInWater(),
				companion.getAirSupply(),
				companion.getMaxAirSupply());
	}

	private void measureWaterColumn(ServerLevel level, int x, int feetY, int z) {
		int maxY = Math.min(level.getMaxY() - 1, feetY + 16);
		int minY = Math.max(level.getMinY(), feetY - 12);

		int surfaceY = feetY;
		for (int y = feetY; y <= maxY; y++) {
			if (isWaterAt(level, x, y, z)) {
				surfaceY = y;
			} else if (y > feetY) {
				break;
			}
		}

		int floorY = feetY - 1;
		for (int y = surfaceY; y >= minY; y--) {
			cursor.set(x, y, z);
			var state = level.getBlockState(cursor);
			if (!state.getFluidState().is(FluidTags.WATER) && !state.getCollisionShape(level, cursor).isEmpty()) {
				floorY = y;
				break;
			}
			floorY = y - 1;
		}

		measuredSurfaceY = surfaceY;
		measuredFloorY = floorY;
		measuredDepth = Math.max(1, surfaceY - floorY);
	}

	private boolean isWaterAt(ServerLevel level, int x, int y, int z) {
		cursor.set(x, y, z);
		return level.getFluidState(cursor).is(FluidTags.WATER);
	}

	private static float rotateToward(float current, float target, float maxStep) {
		float delta = Mth.wrapDegrees(target - current);
		return current + Mth.clamp(delta, -maxStep, maxStep);
	}
}
