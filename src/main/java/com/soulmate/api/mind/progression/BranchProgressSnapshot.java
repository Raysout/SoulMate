package com.soulmate.api.mind.progression;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Read-only snapshot of a companion's progress in a single life branch.
 */
public record BranchProgressSnapshot(
		Identifier branchId,
		int level,
		float xp,
		float xpToNext,
		boolean unlocked) {

	public BranchProgressSnapshot {
		Objects.requireNonNull(branchId, "branchId");
		level = Math.max(0, level);
		xp = Float.isFinite(xp) ? Math.max(0.0f, xp) : 0.0f;
		xpToNext = Float.isFinite(xpToNext) ? Math.max(0.0f, xpToNext) : 0.0f;
	}

	public float progressFraction() {
		return xpToNext <= 0.0f ? 1.0f : Math.clamp(xp / xpToNext, 0.0f, 1.0f);
	}
}
