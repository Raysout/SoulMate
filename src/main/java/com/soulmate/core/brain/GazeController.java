package com.soulmate.core.brain;

import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.util.Mth;

/**
 * Single priority-layered authority for where the companion looks.
 * Prevents conflicts between LookControl, MoveControl, block-breaking, item tossing, and idle look-around.
 */
public final class GazeController {
	public enum Priority {
		BLOCK_BREAK(10, 35.0f, 85.0f, false),
		INTERACT_AND_TOSS(20, 24.0f, 85.0f, true),
		COMBAT(30, 32.0f, 70.0f, true),
		NAVIGATION_DEST(40, 16.0f, 35.0f, false),
		IDLE(50, 18.0f, 55.0f, true);

		final int rank;
		final float maxYaw;
		final float maxPitch;
		final boolean rotateIdleShoulders;

		Priority(int rank, float maxYaw, float maxPitch, boolean rotateIdleShoulders) {
			this.rank = rank;
			this.maxYaw = maxYaw;
			this.maxPitch = maxPitch;
			this.rotateIdleShoulders = rotateIdleShoulders;
		}
	}

	private final CompanionEntity companion;
	private Priority activePriority;
	private double targetX;
	private double targetY;
	private double targetZ;
	private long holdUntilGameTime = Long.MIN_VALUE;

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

	public void clearAtOrBelow(Priority minPriorityToClear) {
		if (activePriority != null && activePriority.rank >= minPriorityToClear.rank) {
			clearAll();
		}
	}

	public void clearAll() {
		this.activePriority = null;
		this.holdUntilGameTime = Long.MIN_VALUE;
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
		if (!locomotionActive && activePriority.rotateIdleShoulders) {
			float bodyDiff = Mth.wrapDegrees(companion.yHeadRot - companion.yBodyRot);
			companion.yBodyRot += Mth.clamp(bodyDiff, -14.0f, 14.0f);
		}
	}

	public String debugSummary() {
		return activePriority != null ? activePriority.name() : "NONE";
	}
}
