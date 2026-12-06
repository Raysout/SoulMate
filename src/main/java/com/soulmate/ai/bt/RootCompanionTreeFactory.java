package com.soulmate.ai.bt;

import com.soulmate.ai.bt.composite.PrioritySelectorNode;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.registry.BehaviorBranchRegistry;

import java.util.ArrayList;
import java.util.List;

/**
 * Dynamically builds the companion's root Behavior Tree from all registered {@link BehaviorBranch} entries.
 */
public final class RootCompanionTreeFactory {
	private RootCompanionTreeFactory() {
	}

	public static PrioritySelectorNode create(BehaviorBranchRegistry registry) {
		List<BehaviorBranch> ordered = registry.orderedBranches();
		List<PrioritySelectorNode.Entry> entries = new ArrayList<>(ordered.size());
		for (int i = 0; i < ordered.size(); i++) {
			BehaviorBranch branch = ordered.get(i);
			entries.add(new PrioritySelectorNode.Entry(branch.id(), branch.priority(), branch.nodeFactory().get()));
		}
		return new PrioritySelectorNode(entries);
	}
}
