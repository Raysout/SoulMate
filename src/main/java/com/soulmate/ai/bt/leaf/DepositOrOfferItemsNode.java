package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

public final class DepositOrOfferItemsNode implements BtNode {
	private final int maxStacks;
	private final String completionPrefix;

	public DepositOrOfferItemsNode(int maxStacks, String completionPrefix) {
		this.maxStacks = Math.max(1, maxStacks);
		this.completionPrefix = completionPrefix;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		view.pickupNearbyItems(3.0);
		int given = view.offerCollectedItemsToOwner(maxStacks);
		String summary = given > 0
				? completionPrefix + " (handed over " + given + " item(s))."
				: completionPrefix + ".";
		view.completeActiveTask(summary);
		return BtStatus.SUCCESS;
	}
}
