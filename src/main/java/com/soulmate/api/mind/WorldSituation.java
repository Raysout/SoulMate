package com.soulmate.api.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Optional;

/**
 * Lightweight, immutable snapshot of the world around the companion and its owner.
 * Updated periodically by {@code SituationSensor} so impulses and future reactions share one read-only view.
 */
public record WorldSituation(
		boolean ownerPresent,
		double ownerDistanceSq,
		float ownerHealthRatio,
		boolean ownerHungry,
		boolean ownerCrouchGreeting,
		OwnerActivity ownerActivity,
		boolean raining,
		boolean nightTime,
		int blockLight,
		boolean underRoof,
		boolean hostileNearOwner,
		double hostileNearOwnerDistSq,
		Optional<PointOfInterest> nearbyPoi,
		Optional<BlockPos3i> nearbyShelter,
		long updatedGameTime) {

	/**
	 * Compact compatibility constructor for tests and simple snapshots without POI/shelter fields.
	 */
	public WorldSituation(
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
		this(
				ownerPresent,
				ownerDistanceSq,
				ownerHealthRatio,
				false,
				false,
				ownerActivity,
				raining,
				nightTime,
				blockLight,
				underRoof,
				hostileNearOwner,
				hostileNearOwnerDistSq,
				Optional.empty(),
				Optional.empty(),
				updatedGameTime);
	}

	public WorldSituation {
		nearbyPoi = nearbyPoi != null ? nearbyPoi : Optional.empty();
		nearbyShelter = nearbyShelter != null ? nearbyShelter : Optional.empty();
	}

	public static final WorldSituation EMPTY = new WorldSituation(
			false,
			Double.MAX_VALUE,
			1.0f,
			false,
			false,
			OwnerActivity.UNKNOWN,
			false,
			false,
			15,
			false,
			false,
			Double.MAX_VALUE,
			Optional.empty(),
			Optional.empty(),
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

	public boolean ownerNeedsFood() {
		return ownerPresent && (isOwnerLowHealth() || ownerHungry);
	}
}
