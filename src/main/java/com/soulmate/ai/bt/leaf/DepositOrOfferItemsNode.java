package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

import java.util.Map;
import java.util.function.Supplier;

public final class DepositOrOfferItemsNode implements BtNode {
	private static final long CATCH_WAIT_TICKS = 6L;

	private final int maxStacks;
	private final String completionPrefix;
	private final Supplier<Map<String, Integer>> beforeSnapshotSupplier;
	private final String optionalItemSpec;

	private boolean tossed = false;
	private int tossedCount = 0;
	private long tossedAtGameTime = Long.MIN_VALUE;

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
		long now = ctx.gameTime();
		view.stopNavigation();
		boolean ownerVisible = view.isOwnerOnline() && view.isOwnerInSameDimension();
		if (ownerVisible && !tossed) {
			// Kernel Look-Before-Act: face the owner cleanly before tossing items
			if (!view.focusWorldAction(view.ownerX(), view.ownerEyeY(), view.ownerZ())) {
				return BtStatus.RUNNING;
			}
		} else if (ownerVisible) {
			view.lookAt(view.ownerX(), view.ownerEyeY(), view.ownerZ());
		}

		if (!tossed) {
			tossedCount = beforeSnapshotSupplier != null
					? view.offerGainedItemsToOwner(beforeSnapshotSupplier.get(), optionalItemSpec)
					: view.offerCollectedItemsToOwner(maxStacks);
			tossed = true;
			tossedAtGameTime = now;
			if (tossedCount > 0) {
				view.swingHand();
				return BtStatus.RUNNING;
			}
		}

		if (tossedCount > 0 && now - tossedAtGameTime < CATCH_WAIT_TICKS) {
			return BtStatus.RUNNING;
		}

		String summary = tossedCount > 0
				? completionPrefix + " (tossed " + tossedCount + " item(s))."
				: completionPrefix + ".";
		reset();
		view.completeActiveTask(summary);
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
