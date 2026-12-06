package com.soulmate.api.bt;

import java.util.Objects;

/**
 * Safe food gathering target discovered by world sensors/queries.
 */
public record FoodTarget(Kind kind, BlockPos3i pos, int entityId) {
	public enum Kind {
		DROPPED_ITEM,
		RIPE_CROP,
		WILD_ANIMAL
	}

	public FoodTarget {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(pos, "pos");
	}
}
