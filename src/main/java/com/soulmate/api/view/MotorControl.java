package com.soulmate.api.view;

import com.soulmate.api.pathing.PathStepStatus;

/**
 * High-level locomotion and 3D A* navigation controls for a companion.
 */
public interface MotorControl {
	MotorControl NOOP = new MotorControl() {
		@Override public boolean navigateToOwner(double speedModifier) { return false; }
		@Override public PathStepStatus stepToBlock(
				int x, int y, int z, double reachDistance, double speedModifier,
				boolean requireLineOfSight, boolean allowThroughLeaves, boolean allowModifyTerrain) {
			return PathStepStatus.UNREACHABLE;
		}
		@Override public void stop() {}
		@Override public boolean isNavigating() { return false; }
		@Override public boolean teleportNearOwner() { return false; }
	};

	boolean navigateToOwner(double speedModifier);

	PathStepStatus stepToBlock(
			int x,
			int y,
			int z,
			double reachDistance,
			double speedModifier,
			boolean requireLineOfSight,
			boolean allowThroughLeaves,
			boolean allowModifyTerrain);

	void stop();

	boolean isNavigating();

	boolean teleportNearOwner();
}
