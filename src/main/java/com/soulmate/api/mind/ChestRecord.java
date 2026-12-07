package com.soulmate.api.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Compact memory snapshot of a remembered base chest or barrel and the item categories last observed inside it.
 */
public record ChestRecord(
		BlockPos3i pos,
		Set<ChestCategory> categories,
		long lastInspectedTick) {

	public ChestRecord {
		Objects.requireNonNull(pos, "pos");
		if (categories == null || categories.isEmpty()) {
			categories = Set.of();
		} else {
			categories = Collections.unmodifiableSet(EnumSet.copyOf(categories));
		}
	}

	public boolean hasCategory(ChestCategory category) {
		return category != null && categories.contains(category);
	}
}
