package com.soulmate.ai.bt.leaf;

import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Ambient idle leaf: looks toward the nearby owner or periodically glances around using gameTime intervals.
 */
public final class IdleLookAroundNode implements BtNode {
	private static final double LOOK_AT_OWNER_DIST_SQ = 10.0 * 10.0;
	private static final long GLANCE_INTERVAL_TICKS = 50L;

	private long nextGlanceGameTime = Long.MIN_VALUE;
	private double glanceOffsetX = 2.0;
	private double glanceOffsetZ = 0.0;
	private int glanceStep = 0;

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		long now = ctx.gameTime();

		boolean ownerPresent = ctx.blackboard()
				.get(CompanionMemoryKeys.OWNER_PRESENT, now)
				.orElse(view.social().isOwnerOnline() && view.social().isOwnerInSameDimension());
		double distSq = ctx.blackboard()
				.get(CompanionMemoryKeys.OWNER_DISTANCE_SQ, now)
				.orElse(view.social().distanceToOwnerSq());

		if (ownerPresent && distSq <= LOOK_AT_OWNER_DIST_SQ) {
			view.body().lookAt(view.social().ownerX(), view.social().ownerEyeY(), view.social().ownerZ());
			return BtStatus.RUNNING;
		}

		if (nextGlanceGameTime == Long.MIN_VALUE || now >= nextGlanceGameTime) {
			double angle = (glanceStep * 1.1) % (Math.PI * 2.0);
			glanceStep++;
			glanceOffsetX = Math.cos(angle) * 4.0;
			glanceOffsetZ = Math.sin(angle) * 4.0;
			nextGlanceGameTime = now + GLANCE_INTERVAL_TICKS;
		}

		view.body().lookAt(view.x() + glanceOffsetX, view.y() + 1.5, view.z() + glanceOffsetZ);
		return BtStatus.RUNNING;
	}

	@Override
	public void onStop(BtContext ctx) {
		nextGlanceGameTime = Long.MIN_VALUE;
	}
}
