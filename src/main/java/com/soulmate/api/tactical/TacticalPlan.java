package com.soulmate.api.tactical;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtNode;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Actionable tactical recommendation produced by a {@link TacticalAdvisor}.
 * Carries an optional self-contained {@link BtNode} factory so navigation leaves execute any core or addon tactic
 * without hardcoding tactic-specific state machines.
 */
public record TacticalPlan(
		Action action,
		BlockPos3i focusPos,
		int desiredCount,
		String reason,
		Supplier<BtNode> actionFactory) {

	public enum Action {
		NONE,
		GATHER_SCAFFOLD,
		SAFE_DESCEND,
		CUSTOM
	}

	public TacticalPlan {
		Objects.requireNonNull(action, "action");
		reason = reason != null ? reason : "";
	}

	public TacticalPlan(Action action, BlockPos3i focusPos, int desiredCount, String reason) {
		this(action, focusPos, desiredCount, reason, null);
	}

	public boolean hasExecutableAction() {
		return actionFactory != null;
	}

	public Optional<BtNode> createAction() {
		return actionFactory != null ? Optional.ofNullable(actionFactory.get()) : Optional.empty();
	}

	public static TacticalPlan none() {
		return new TacticalPlan(Action.NONE, null, 0, "none", null);
	}

	public static TacticalPlan gatherScaffold(BlockPos3i blockPos, int count, String reason) {
		return new TacticalPlan(Action.GATHER_SCAFFOLD, blockPos, Math.max(1, count), reason, null);
	}

	public static TacticalPlan gatherScaffold(
			BlockPos3i blockPos, int count, String reason, Supplier<BtNode> actionFactory) {
		return new TacticalPlan(Action.GATHER_SCAFFOLD, blockPos, Math.max(1, count), reason, actionFactory);
	}

	public static TacticalPlan safeDescend(String reason) {
		return new TacticalPlan(Action.SAFE_DESCEND, null, 0, reason, null);
	}

	public static TacticalPlan custom(String reason, Supplier<BtNode> actionFactory) {
		return new TacticalPlan(Action.CUSTOM, null, 0, reason, Objects.requireNonNull(actionFactory, "actionFactory"));
	}
}
