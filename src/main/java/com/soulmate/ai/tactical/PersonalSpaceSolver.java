package com.soulmate.ai.tactical;

/**
 * Pure-Java personal-space and anti-line-of-sight geometry solver.
 * Computes polite flank standing offsets beside/behind the owner (outside their forward aim cone)
 * so the companion never crowds chests, tunnels, mining beams, or bow lines of fire.
 */
public final class PersonalSpaceSolver {
	// Preferred angles relative to owner's forward look direction (degrees): right/left side-rear flanks
	private static final double[] FLANK_ANGLES_DEG = {85.0, -85.0, 120.0, -120.0, 155.0, -155.0};
	private static final double AIM_CONE_COS_THRESHOLD = 0.88; // ~28 deg half-cone directly in front of owner

	private PersonalSpaceSolver() {
	}

	/**
	 * Returns ordered {@code (dx, dz)} offsets around the owner on polite side/rear flanks at the given radius.
	 * Uses Minecraft yaw convention: {@code forwardX = -sin(yaw)}, {@code forwardZ = cos(yaw)}.
	 */
	public static double[][] computePoliteFlankOffsets(float ownerYawDeg, double radius) {
		double r = Math.max(1.5, radius);
		double[][] out = new double[FLANK_ANGLES_DEG.length][2];
		for (int i = 0; i < FLANK_ANGLES_DEG.length; i++) {
			double angleRad = Math.toRadians(ownerYawDeg + FLANK_ANGLES_DEG[i]);
			out[i][0] = -Math.sin(angleRad) * r;
			out[i][1] = Math.cos(angleRad) * r;
		}
		return out;
	}

	/**
	 * Checks whether the companion stands directly inside the owner's forward aim cone within {@code maxDist}.
	 */
	public static boolean isInOwnerAimCone(
			double ownerX, double ownerZ, float ownerYawDeg,
			double compX, double compZ, double maxDist) {
		double dx = compX - ownerX;
		double dz = compZ - ownerZ;
		double distSq = dx * dx + dz * dz;
		if (distSq < 0.25 || distSq > maxDist * maxDist) {
			return false;
		}
		double dist = Math.sqrt(distSq);
		double yawRad = Math.toRadians(ownerYawDeg);
		double fwdX = -Math.sin(yawRad);
		double fwdZ = Math.cos(yawRad);
		double dot = (dx / dist) * fwdX + (dz / dist) * fwdZ;
		return dot >= AIM_CONE_COS_THRESHOLD;
	}
}
