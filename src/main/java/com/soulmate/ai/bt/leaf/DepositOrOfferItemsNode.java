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
	private final String localizedKeyWithItems;
	private final String localizedKeyNoItems;
	private final Object[] localizedPrefixArgs;
	private final Supplier<Map<String, Integer>> beforeSnapshotSupplier;
	private final String optionalItemSpec;

	private boolean tossed = false;
	private int tossedCount = 0;
	private long tossedAtGameTime = Long.MIN_VALUE;

	public DepositOrOfferItemsNode(int maxStacks, String completionPrefix) {
		this.maxStacks = Math.max(1, maxStacks);
		this.completionPrefix = completionPrefix;
		this.localizedKeyWithItems = null;
		this.localizedKeyNoItems = null;
		this.localizedPrefixArgs = new Object[0];
		this.beforeSnapshotSupplier = null;
		this.optionalItemSpec = "";
	}

	public DepositOrOfferItemsNode(
			Supplier<Map<String, Integer>> beforeSnapshotSupplier,
			String optionalItemSpec,
			String completionPrefix) {
		this.maxStacks = 8;
		this.completionPrefix = completionPrefix;
		this.localizedKeyWithItems = null;
		this.localizedKeyNoItems = null;
		this.localizedPrefixArgs = new Object[0];
		this.beforeSnapshotSupplier = beforeSnapshotSupplier;
		this.optionalItemSpec = optionalItemSpec != null ? optionalItemSpec : "";
	}

	private DepositOrOfferItemsNode(
			Supplier<Map<String, Integer>> beforeSnapshotSupplier,
			String optionalItemSpec,
			String localizedKeyWithItems,
			String localizedKeyNoItems,
			Object[] localizedPrefixArgs) {
		this.maxStacks = 8;
		this.completionPrefix = "";
		this.localizedKeyWithItems = localizedKeyWithItems;
		this.localizedKeyNoItems = localizedKeyNoItems;
		this.localizedPrefixArgs = localizedPrefixArgs != null ? localizedPrefixArgs.clone() : new Object[0];
		this.beforeSnapshotSupplier = beforeSnapshotSupplier;
		this.optionalItemSpec = optionalItemSpec != null ? optionalItemSpec : "";
	}

	public static DepositOrOfferItemsNode localized(
			Supplier<Map<String, Integer>> beforeSnapshotSupplier,
			String optionalItemSpec,
			String keyWithItems,
			String keyNoItems,
			Object... prefixArgs) {
		return new DepositOrOfferItemsNode(
				beforeSnapshotSupplier, optionalItemSpec, keyWithItems, keyNoItems, prefixArgs);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		long now = ctx.gameTime();
		view.motor().stop();
		boolean ownerVisible = view.social().isOwnerOnline() && view.social().isOwnerInSameDimension();
		if (ownerVisible && !tossed) {
			// Kernel Look-Before-Act: face the owner cleanly before tossing items
			if (!view.body().focusWorldAction(view.social().ownerX(), view.social().ownerEyeY(), view.social().ownerZ())) {
				return BtStatus.RUNNING;
			}
		} else if (ownerVisible) {
			view.body().lookAt(view.social().ownerX(), view.social().ownerEyeY(), view.social().ownerZ());
		}

		if (!tossed) {
			tossedCount = beforeSnapshotSupplier != null
					? view.offerGainedItemsToOwner(beforeSnapshotSupplier.get(), optionalItemSpec)
					: view.offerCollectedItemsToOwner(maxStacks);
			tossed = true;
			tossedAtGameTime = now;
			if (tossedCount > 0) {
				view.body().swingHand();
				return BtStatus.RUNNING;
			}
		}

		if (tossedCount > 0 && now - tossedAtGameTime < CATCH_WAIT_TICKS) {
			return BtStatus.RUNNING;
		}

		int given = tossedCount;
		reset();
		if (localizedKeyWithItems != null && localizedKeyNoItems != null) {
			if (given > 0) {
				Object[] args = new Object[localizedPrefixArgs.length + 1];
				System.arraycopy(localizedPrefixArgs, 0, args, 0, localizedPrefixArgs.length);
				args[localizedPrefixArgs.length] = given;
				view.social().notifyOwnerLocalized(localizedKeyWithItems, args);
			} else {
				view.social().notifyOwnerLocalized(localizedKeyNoItems, localizedPrefixArgs);
			}
			view.orders().completeActiveTask("");
			return BtStatus.SUCCESS;
		}
		String summary = given > 0
				? completionPrefix + " (tossed " + given + " item(s))."
				: completionPrefix + ".";
		view.orders().completeActiveTask(summary);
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
