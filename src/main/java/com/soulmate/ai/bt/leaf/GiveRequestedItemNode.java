package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Atomic BT leaf that hands requested matching items from the companion's inventory to the owner.
 */
public final class GiveRequestedItemNode implements BtNode {
	private final String itemSpec;
	private final int requestedCount;

	public GiveRequestedItemNode(String itemSpec, int requestedCount) {
		this.itemSpec = itemSpec != null ? itemSpec : "any";
		this.requestedCount = Math.max(1, requestedCount);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		if (!view.isOwnerOnline() || !view.isOwnerInSameDimension()) {
			view.failActiveRequest("You're too far away right now.");
			return BtStatus.FAILURE;
		}
		view.stopNavigation();
		view.lookAt(view.ownerX(), view.ownerEyeY(), view.ownerZ());
		int given = view.transferMatchingItemsToOwner(itemSpec, requestedCount);
		if (given > 0) {
			view.swingHand();
			view.completeActiveRequest("Here you go! Gave you " + given + "x " + itemSpec + ".");
			return BtStatus.SUCCESS;
		}
		view.failActiveRequest("Sorry, I don't have any '" + itemSpec + "' left to share.");
		return BtStatus.FAILURE;
	}
}
