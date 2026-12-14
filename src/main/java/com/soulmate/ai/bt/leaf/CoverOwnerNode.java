package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Atomic BT leaf that stays tightly beside the owner for a delta-time duration,
 * fending off nearby hostiles and completing smoothly once the area is covered.
 */
public final class CoverOwnerNode implements BtNode {
	private static final double COVER_RADIUS_SQ = 3.2 * 3.2;
	private static final double HOSTILE_DETECT_RADIUS = 6.0;

	private final long durationTicks;
	private long elapsedTicks = 0L;

	public CoverOwnerNode(long durationTicks) {
		this.durationTicks = Math.max(20L, durationTicks);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		if (!view.social().isOwnerOnline() || !view.social().isOwnerInSameDimension()) {
			reset();
			view.social().notifyOwnerLocalized("message.soulmate.request.cover.lost_sight");
			view.orders().failActiveRequest("");
			return BtStatus.FAILURE;
		}

		elapsedTicks += Math.max(1L, ctx.deltaTicks());
		boolean assisted = view.social().assistOwnerAgainstHostiles(HOSTILE_DETECT_RADIUS);
		if (!assisted) {
			if (view.social().distanceToOwnerSq() > COVER_RADIUS_SQ) {
				view.motor().navigateToOwner(1.18);
			} else {
				view.motor().stop();
				view.body().lookAt(view.social().ownerX(), view.social().ownerEyeY(), view.social().ownerZ());
			}
		}

		if (elapsedTicks >= durationTicks) {
			view.motor().stop();
			reset();
			view.social().notifyOwnerLocalized("message.soulmate.request.cover.all_clear");
			view.orders().completeActiveRequest("");
			return BtStatus.SUCCESS;
		}
		return BtStatus.RUNNING;
	}

	private void reset() {
		elapsedTicks = 0L;
	}

	@Override
	public void onStop(BtContext ctx) {
		reset();
		ctx.companion().motor().stop();
	}
}
