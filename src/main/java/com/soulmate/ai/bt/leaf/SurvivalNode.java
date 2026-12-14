package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

/**
 * Priority 100 Survival branch: escapes immediate hazards (lava/fire/drowning) and eats food at low HP.
 */
public final class SurvivalNode implements BtNode {
	private static final float EAT_HP_RATIO = 0.65f;
	private static final long EAT_COOLDOWN_TICKS = 40L;

	private long lastEatGameTime = Long.MIN_VALUE;

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		if (view.isInImmediateDanger()) {
			return view.escapeDanger() ? BtStatus.SUCCESS : BtStatus.RUNNING;
		}
		long now = ctx.gameTime();
		boolean needsFood = view.health() < view.maxHealth() * EAT_HP_RATIO
				|| view.body().vitals().isStarving();
		if (needsFood
				&& (lastEatGameTime == Long.MIN_VALUE || now - lastEatGameTime >= EAT_COOLDOWN_TICKS)) {
			if (view.bag().tryEatFood()) {
				lastEatGameTime = now;
				return BtStatus.SUCCESS;
			}
		}
		return BtStatus.FAILURE;
	}
}
