package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Atomic BT leaf that hands requested matching items from the companion's inventory to the owner.
 */
public final class GiveRequestedItemNode implements BtNode {
	private static final long CATCH_WAIT_TICKS = 6L;

	private final String itemSpec;
	private final int requestedCount;

	private boolean tossed = false;
	private int tossedCount = 0;
	private long tossedAtGameTime = Long.MIN_VALUE;

	public GiveRequestedItemNode(String itemSpec, int requestedCount) {
		this.itemSpec = itemSpec != null ? itemSpec : "any";
		this.requestedCount = Math.max(1, requestedCount);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		if (!view.isOwnerOnline() || !view.isOwnerInSameDimension()) {
			reset();
			view.failActiveRequest("You're too far away right now.");
			return BtStatus.FAILURE;
		}
		long now = ctx.gameTime();
		view.stopNavigation();
		if (!tossed) {
			if (!view.focusWorldAction(view.ownerX(), view.ownerEyeY(), view.ownerZ())) {
				return BtStatus.RUNNING;
			}
			tossedCount = view.transferMatchingItemsToOwner(itemSpec, requestedCount);
			tossed = true;
			tossedAtGameTime = now;
			if (tossedCount <= 0) {
				reset();
				view.failActiveRequest("Sorry, I don't have any '" + itemSpec + "' left to share.");
				return BtStatus.FAILURE;
			}
			view.swingHand();
			return BtStatus.RUNNING;
		}

		if (now - tossedAtGameTime < CATCH_WAIT_TICKS) {
			return BtStatus.RUNNING;
		}

		int given = tossedCount;
		reset();
		view.completeActiveRequest("Here you go! Tossed you " + given + "x " + itemSpec + ".");
		return BtStatus.SUCCESS;
	}

	private void reset() {
		tossed = false;
		tossedCount = 0;
		tossedAtGameTime = Long.MIN_VALUE;
	}

	@Override
	public void onStop(BtContext ctx) {
		reset();
	}
}
