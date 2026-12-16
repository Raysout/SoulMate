package com.soulmate.api.mind.progression;

import com.soulmate.api.bt.BlockPos3i;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Immutable event emitted when the companion observes its owner performing a branch activity
 * or practices a branch activity itself.
 */
public record ObservationEvent(
		Identifier branchId,
		String actionTag,
		float baseXp,
		BlockPos3i pos,
		long gameTime,
		boolean fromPractice) {

	public ObservationEvent {
		Objects.requireNonNull(branchId, "branchId");
		actionTag = actionTag != null ? actionTag : "";
		baseXp = Float.isFinite(baseXp) ? Math.max(0.0f, baseXp) : 0.0f;
		pos = pos != null ? pos : new BlockPos3i(0, 0, 0);
	}
}
