package com.soulmate.api.mind.progression;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Emitted when a companion unlocks or levels up a life branch (e.g. Lv. 0 -> Lv. 1 via observation).
 */
public record LearningMoment(
		Identifier branchId,
		int newLevel,
		boolean viaObservation,
		long gameTime) {

	public LearningMoment {
		Objects.requireNonNull(branchId, "branchId");
		newLevel = Math.max(1, newLevel);
	}
}
