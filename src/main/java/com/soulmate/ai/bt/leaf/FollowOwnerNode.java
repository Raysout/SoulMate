package com.soulmate.ai.bt.leaf;

import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Keeps the companion at a comfortable following distance from its owner without crowding them.
 */
public final class FollowOwnerNode implements BtNode {
	private static final double START_FOLLOW_DIST_SQ = 4.5 * 4.5;
	private static final double STOP_FOLLOW_DIST_SQ = 2.8 * 2.8;
	private static final double TELEPORT_DIST_SQ = 28.0 * 28.0;
	private static final double FOLLOW_SPEED = 1.05;

	private boolean following = false;

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		boolean ownerPresent = ctx.blackboard()
				.get(CompanionMemoryKeys.OWNER_PRESENT, ctx.gameTime())
				.orElse(view.isOwnerOnline() && view.isOwnerInSameDimension());
		if (!ownerPresent) {
			return BtStatus.FAILURE;
		}

		double distSq = ctx.blackboard()
				.get(CompanionMemoryKeys.OWNER_DISTANCE_SQ, ctx.gameTime())
				.orElse(view.distanceToOwnerSq());

		if (distSq > TELEPORT_DIST_SQ) {
			following = false;
			view.stopNavigation();
			return view.teleportNearOwner() ? BtStatus.SUCCESS : BtStatus.FAILURE;
		}

		double thresholdSq = following ? STOP_FOLLOW_DIST_SQ : START_FOLLOW_DIST_SQ;
		if (distSq > thresholdSq) {
			following = true;
			view.lookAt(view.ownerX(), view.ownerEyeY(), view.ownerZ());
			view.navigateTo(view.ownerX(), view.ownerY(), view.ownerZ(), FOLLOW_SPEED);
			return BtStatus.RUNNING;
		}

		if (following) {
			following = false;
			view.stopNavigation();
		}
		return BtStatus.FAILURE;
	}

	@Override
	public void onStop(BtContext ctx) {
		following = false;
		ctx.companion().stopNavigation();
	}
}
