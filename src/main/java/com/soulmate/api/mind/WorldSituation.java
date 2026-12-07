package com.soulmate.api.mind;

/**
 * Lightweight, immutable snapshot of the world around the companion and its owner.
 * Updated periodically by {@code SituationSensor} so impulses and future reactions share one read-only view.
 */
public record WorldSituation(
		boolean ownerPresent,
		double ownerDistanceSq,
		float ownerHealthRatio,
		OwnerActivity ownerActivity,
		boolean raining,
		boolean nightTime,
		int blockLight,
		boolean underRoof,
		boolean hostileNearOwner,
		double hostileNearOwnerDistSq,
		long updatedGameTime) {

	public static final WorldSituation EMPTY = new WorldSituation(
			false,
			Double.MAX_VALUE,
			1.0f,
			OwnerActivity.UNKNOWN,
			false,
			false,
			15,
			false,
			false,
			Double.MAX_VALUE,
			-1L);

	public double ownerDistance() {
		return ownerPresent && ownerDistanceSq < Double.MAX_VALUE ? Math.sqrt(ownerDistanceSq) : Double.MAX_VALUE;
	}

	public boolean isDark() {
		return blockLight <= 5;
	}

	public boolean isOwnerLowHealth() {
		return ownerPresent && ownerHealthRatio <= 0.5f;
	}
}
