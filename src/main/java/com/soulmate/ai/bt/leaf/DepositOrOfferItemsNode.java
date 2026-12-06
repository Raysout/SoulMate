package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

import java.util.Map;
import java.util.function.Supplier;

public final class DepositOrOfferItemsNode implements BtNode {
	private final int maxStacks;
	private final String completionPrefix;
	private final Supplier<Map<String, Integer>> beforeSnapshotSupplier;
	private final String optionalItemSpec;

	public DepositOrOfferItemsNode(int maxStacks, String completionPrefix) {
		this.maxStacks = Math.max(1, maxStacks);
		this.completionPrefix = completionPrefix;
		this.beforeSnapshotSupplier = null;
		this.optionalItemSpec = "";
	}

	public DepositOrOfferItemsNode(
			Supplier<Map<String, Integer>> beforeSnapshotSupplier,
			String optionalItemSpec,
			String completionPrefix) {
		this.maxStacks = 8;
		this.completionPrefix = completionPrefix;
		this.beforeSnapshotSupplier = beforeSnapshotSupplier;
		this.optionalItemSpec = optionalItemSpec != null ? optionalItemSpec : "";
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		view.pickupNearbyItems(3.0);
		int given = beforeSnapshotSupplier != null
				? view.offerGainedItemsToOwner(beforeSnapshotSupplier.get(), optionalItemSpec)
				: view.offerCollectedItemsToOwner(maxStacks);
		String summary = given > 0
				? completionPrefix + " (handed over " + given + " item(s))."
				: completionPrefix + ".";
		view.completeActiveTask(summary);
		return BtStatus.SUCCESS;
	}
}
