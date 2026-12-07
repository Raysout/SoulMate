package com.soulmate.core.brain;

import com.soulmate.ai.pathing.AStarPathfinder;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.util.Mth;

/**
 * Single priority-layered authority for where the companion looks.
 * Prevents conflicts between LookControl, MoveControl, block-breaking/placing/using, item tossing, and idle look-around.
 * <p>
 * Kernel rule: every world action (breaking, placing, or interacting with doors/gates/buttons/levers) goes through
 * {@link #focusAndAim(double, double, double, long, long)}, which overrides lower gaze priorities, turns both head
 * and shoulders smoothly toward the target, and confirms alignment so the companion never acts behind its back.
 */
public final class GazeController {
	public enum Priority {
		WORLD_ACTION(10, 42.0f, 75.0f, true, 26.0f),
		INTERACT_AND_TOSS(20, 18.0f, 38.0f, true, 12.0f),
		COMBAT(30, 26.0f, 45.0f, true, 18.0f),
		NAVIGATION_DEST(40, 11.0f, 22.0f, false, 0.0f),
		IDLE(50, 9.0f, 20.0f, true, 7.5f);

		final int rank;
		final float maxYaw;
		final float maxPitch;
		final boolean rotateShoulders;
		final float bodyTurnPerTick;

		Priority(int rank, float maxYaw, float maxPitch, boolean rotateShoulders, float bodyTurnPerTick) {
			this.rank = rank;
			this.maxYaw = maxYaw;
			this.maxPitch = maxPitch;
			this.rotateShoulders = rotateShoulders;
			this.bodyTurnPerTick = bodyTurnPerTick;
		}
	}

	private static final float MAX_AIM_YAW_ERR_DEG = 36.0f;
	private static final float MAX_AIM_BODY_ERR_DEG = 60.0f;
	private static final float MAX_AIM_PITCH_ERR_DEG = 40.0f;
	private static final long MAX_AIM_WAIT_TICKS = 7L;

	private final CompanionEntity companion;
	private Priority activePriority;
	private double targetX;
	private double targetY;
	private double targetZ;
	private long holdUntilGameTime = Long.MIN_VALUE;

	private long aimTargetKey = Long.MIN_VALUE;
	private long aimStartedTick = Long.MIN_VALUE;
	private long lastAimCheckTick = Long.MIN_VALUE;

	public GazeController(CompanionEntity companion) {
		this.companion = companion;
	}

	public void request(Priority priority, double x, double y, double z, long holdTicks, long gameTime) {
		if (priority == null) {
			return;
		}
		boolean expired = activePriority == null || gameTime > holdUntilGameTime;
		if (!expired && priority.rank > activePriority.rank) {
			return;
		}
		this.activePriority = priority;
		this.targetX = x;
		this.targetY = y;
		this.targetZ = z;
		this.holdUntilGameTime = gameTime + Math.max(1L, holdTicks);
	}

	/**
	 * Kernel "Look-Before-Act" gate for breaking, placing, or interacting with a block.
	 * Locks {@link Priority#WORLD_ACTION} gaze onto {@code (x, y, z)}, actively turns head &amp; body,
	 * and returns {@code true} once aimed within realistic player tolerance (or after a short safety cap).
	 */
	public boolean focusAndAim(double x, double y, double z, long holdTicks, long gameTime) {
		request(Priority.WORLD_ACTION, x, y, z, Math.max(holdTicks, 4L), gameTime);
		companion.getLookControl().setLookAt(x, y, z, Priority.WORLD_ACTION.maxYaw, Priority.WORLD_ACTION.maxPitch);

		long key = AStarPathfinder.packPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
		if (key != aimTargetKey || lastAimCheckTick == Long.MIN_VALUE || gameTime - lastAimCheckTick > 10L) {
			aimTargetKey = key;
			aimStartedTick = gameTime;
		}
		lastAimCheckTick = gameTime;

		if (isAimedAt(x, y, z)) {
			return true;
		}
		return (gameTime - aimStartedTick) >= MAX_AIM_WAIT_TICKS;
	}

	public boolean isAimedAt(double x, double y, double z) {
		return isAimedWithinTolerance(
				companion.getX(), companion.getEyeY(), companion.getZ(),
				companion.yHeadRot, companion.yBodyRot, companion.getXRot(),
				x, y, z);
	}

	/**
	 * Pure geometric gaze-alignment check (unit-testable without a live Minecraft world).
	 */
	public static boolean isAimedWithinTolerance(
			double eyeX, double eyeY, double eyeZ,
			float headYawDeg, float bodyYawDeg, float pitchDeg,
			double targetX, double targetY, double targetZ) {
		double dx = targetX - eyeX;
		double dy = targetY - eyeY;
		double dz = targetZ - eyeZ;
		double horiz = Math.hypot(dx, dz);
		float desiredPitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.max(0.001, horiz))));
		float pitchErr = Math.abs(desiredPitch - pitchDeg);
		if (pitchErr > MAX_AIM_PITCH_ERR_DEG) {
			return false;
		}
		// Blocks directly beneath/above feet (e.g. PILLAR_UP / DESCEND_BREAK): pitch alone determines natural look
		if (horiz < 0.45) {
			return true;
		}
		float desiredYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f;
		float headErr = Math.abs(Mth.wrapDegrees(desiredYaw - headYawDeg));
		float bodyErr = Math.abs(Mth.wrapDegrees(desiredYaw - bodyYawDeg));
		return headErr <= MAX_AIM_YAW_ERR_DEG && bodyErr <= MAX_AIM_BODY_ERR_DEG;
	}

	public void clearAtOrBelow(Priority minPriorityToClear) {
		if (activePriority != null && activePriority.rank >= minPriorityToClear.rank) {
			clearAll();
		}
	}

	public void clearAll() {
		this.activePriority = null;
		this.holdUntilGameTime = Long.MIN_VALUE;
		this.aimTargetKey = Long.MIN_VALUE;
	}

	public void tick(boolean locomotionActive, long gameTime) {
		if (activePriority == null) {
			return;
		}
		if (gameTime > holdUntilGameTime) {
			clearAll();
			return;
		}
		if (locomotionActive && activePriority == Priority.IDLE) {
			clearAll();
			return;
		}
		if (activePriority == Priority.NAVIGATION_DEST) {
			double dx = targetX - companion.getX();
			double dz = targetZ - companion.getZ();
			if (dx * dx + dz * dz < 0.36) {
				return;
			}
		}
		companion.getLookControl().setLookAt(
				targetX, targetY, targetZ, activePriority.maxYaw, activePriority.maxPitch);

		if (activePriority == Priority.WORLD_ACTION) {
			// Only drive body/entity yaw while an action is actively aiming (or standing still);
			// never hijack MoveControl's steering yaw after the action finishes and the companion walks away.
			boolean activelyAiming = lastAimCheckTick != Long.MIN_VALUE && (gameTime - lastAimCheckTick) <= 1L;
			if (activelyAiming || !locomotionActive) {
				double dx = targetX - companion.getX();
				double dz = targetZ - companion.getZ();
				if (dx * dx + dz * dz > 0.25 * 0.25) {
					float desiredYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
					float bodyDiff = Mth.wrapDegrees(desiredYaw - companion.yBodyRot);
					companion.yBodyRot += Mth.clamp(bodyDiff, -activePriority.bodyTurnPerTick, activePriority.bodyTurnPerTick);
					companion.setYRot(companion.yBodyRot);
				}
			}
		} else if (!locomotionActive && activePriority.rotateShoulders) {
			float bodyDiff = Mth.wrapDegrees(companion.yHeadRot - companion.yBodyRot);
			companion.yBodyRot += Mth.clamp(bodyDiff, -activePriority.bodyTurnPerTick, activePriority.bodyTurnPerTick);
		}
	}

	public String debugSummary() {
		return activePriority != null ? activePriority.name() : "NONE";
	}
}
