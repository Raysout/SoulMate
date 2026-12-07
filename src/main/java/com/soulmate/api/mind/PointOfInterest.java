package com.soulmate.api.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Objects;

/**
 * Nearby point of interest discovered by {@code SituationSensor} for autonomous curiosity and shelter impulses.
 */
public record PointOfInterest(Kind kind, BlockPos3i pos) {
	public enum Kind {
		CAMPFIRE,
		WORKSTATION,
		BED,
		FLOWER,
		CHEST,
		SHELTER,
		NETHER_PORTAL
	}

	public PointOfInterest {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(pos, "pos");
	}
}
