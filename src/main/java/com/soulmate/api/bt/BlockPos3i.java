package com.soulmate.api.bt;

/**
 * Pure-Java integer block coordinate used by public BT contracts so tasks and tests
 * remain decoupled from Minecraft runtime singletons.
 */
public record BlockPos3i(int x, int y, int z) {
	public double distanceSqTo(double px, double py, double pz) {
		double dx = (x + 0.5) - px;
		double dy = (y + 0.5) - py;
		double dz = (z + 0.5) - pz;
		return dx * dx + dy * dy + dz * dz;
	}

	@Override
	public String toString() {
		return x + "," + y + "," + z;
	}
}
