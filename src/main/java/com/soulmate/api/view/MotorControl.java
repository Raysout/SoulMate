package com.soulmate.api.view;

import com.soulmate.api.pathing.PathStepStatus;

/**
 * High-level locomotion and 3D A* navigation controls for a companion.
 */
public interface MotorControl {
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
