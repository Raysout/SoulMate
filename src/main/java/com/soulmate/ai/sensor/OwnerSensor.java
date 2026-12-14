package com.soulmate.ai.sensor;

import com.soulmate.SoulMateMod;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtBlackboard;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.CompanionSensor;
import net.minecraft.resources.Identifier;

public final class OwnerSensor implements CompanionSensor {
	public static final Identifier ID = SoulMateMod.id("owner_sensor");
	private static final int INTERVAL_TICKS = 4;
	private static final long TTL_TICKS = 20L;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int intervalTicks() {
		return INTERVAL_TICKS;
	}

	@Override
	public void sense(BtContext ctx) {
		CompanionView view = ctx.companion();
		BtBlackboard bb = ctx.blackboard();
		long expiresAt = ctx.gameTime() + TTL_TICKS;

		boolean present = view.social().isOwnerOnline() && view.social().isOwnerInSameDimension();
		bb.set(CompanionMemoryKeys.OWNER_PRESENT, present, expiresAt);
		bb.set(CompanionMemoryKeys.COMPANION_POS_SUMMARY, formatPos(view.x(), view.y(), view.z()), expiresAt);

		if (present) {
			bb.set(CompanionMemoryKeys.OWNER_DISTANCE_SQ, view.social().distanceToOwnerSq(), expiresAt);
			bb.set(CompanionMemoryKeys.OWNER_POS_SUMMARY, formatPos(view.social().ownerX(), view.social().ownerY(), view.social().ownerZ()), expiresAt);
		} else {
			bb.remove(CompanionMemoryKeys.OWNER_DISTANCE_SQ);
			bb.remove(CompanionMemoryKeys.OWNER_POS_SUMMARY);
		}
	}

	private static String formatPos(double x, double y, double z) {
		return ((int) Math.floor(x)) + "," + ((int) Math.floor(y)) + "," + ((int) Math.floor(z));
	}
}
