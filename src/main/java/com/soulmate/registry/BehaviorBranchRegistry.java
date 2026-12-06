package com.soulmate.registry;

import com.soulmate.api.bt.BehaviorBranch;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class BehaviorBranchRegistry {
	private final Map<Identifier, BehaviorBranch> branches = new LinkedHashMap<>();

	public void register(BehaviorBranch branch) {
		Objects.requireNonNull(branch, "branch");
		if (branches.containsKey(branch.id())) {
			throw new IllegalArgumentException("Duplicate BehaviorBranch id: " + branch.id());
		}
		branches.put(branch.id(), branch);
	}

	public List<BehaviorBranch> orderedBranches() {
		List<BehaviorBranch> sorted = new ArrayList<>(branches.values());
		Collections.sort(sorted);
		return List.copyOf(sorted);
	}

	public int size() {
		return branches.size();
	}
}
