package com.soulmate.api.bt;

import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * A top-level branch registered into the companion's priority-ordered root Behavior Tree.
 * Lower numeric {@code priority} values execute first (e.g., 100=Survival, 400=FollowOwner, 500=Idle).
 */
public record BehaviorBranch(Identifier id, int priority, Supplier<BtNode> nodeFactory)
		implements Comparable<BehaviorBranch> {

	public BehaviorBranch {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(nodeFactory, "nodeFactory");
	}

	@Override
	public int compareTo(BehaviorBranch other) {
		int cmp = Integer.compare(this.priority, other.priority);
		return cmp != 0 ? cmp : this.id.toString().compareTo(other.id.toString());
	}
}
