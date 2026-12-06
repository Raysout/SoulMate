package com.soulmate.api.tactical;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Objects;

/**
 * Actionable tactical recommendation produced by a {@link TacticalAdvisor}.
 */
public record TacticalPlan(
		Action action,
		BlockPos3i focusPos,
		int desiredCount,
		String reason) {

	public enum Action {
		NONE,
		GATHER_SCAFFOLD,
		SAFE_DESCEND
	}

	public TacticalPlan {
		Objects.requireNonNull(action, "action");
		reason = reason != null ? reason : "";
	}

	public static TacticalPlan none() {
		return new TacticalPlan(Action.NONE, null, 0, "none");
	}

	public static TacticalPlan gatherScaffold(BlockPos3i blockPos, int count, String reason) {
		return new TacticalPlan(Action.GATHER_SCAFFOLD, blockPos, Math.max(1, count), reason);
	}

	public static TacticalPlan safeDescend(String reason) {
		return new TacticalPlan(Action.SAFE_DESCEND, null, 0, reason);
	}
}
