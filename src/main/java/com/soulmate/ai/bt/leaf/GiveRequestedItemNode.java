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
		if (!view.social().isOwnerOnline() || !view.social().isOwnerInSameDimension()) {
			reset();
			view.social().notifyOwnerLocalized("message.soulmate.request.give_item.too_far");
			view.orders().failActiveRequest("");
			return BtStatus.FAILURE;
		}
		long now = ctx.gameTime();
		view.motor().stop();
		if (!tossed) {
			if (!view.body().focusWorldAction(view.social().ownerX(), view.social().ownerEyeY(), view.social().ownerZ())) {
				return BtStatus.RUNNING;
			}
			tossedCount = view.transferMatchingItemsToOwner(itemSpec, requestedCount);
			tossed = true;
			tossedAtGameTime = now;
			if (tossedCount <= 0) {
				reset();
				view.social().notifyOwnerLocalized("message.soulmate.request.give_item.none_left", itemSpec);
				view.orders().failActiveRequest("");
				return BtStatus.FAILURE;
			}
			view.body().swingHand();
			return BtStatus.RUNNING;
		}

		if (now - tossedAtGameTime < CATCH_WAIT_TICKS) {
			return BtStatus.RUNNING;
		}

		int given = tossedCount;
		reset();
		view.social().notifyOwnerLocalized("message.soulmate.request.give_item.tossed", given, itemSpec);
		view.orders().completeActiveRequest("");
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
