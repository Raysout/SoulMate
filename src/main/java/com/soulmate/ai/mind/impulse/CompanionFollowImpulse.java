package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.leaf.FollowOwnerNode;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

/**
 * Core free-time impulse that keeps the companion comfortably alongside its owner,
 * delegating smooth movement and repathing to {@link FollowOwnerNode}.
 */
public final class CompanionFollowImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("follow_owner");
	private static final double START_FOLLOW_DIST_SQ = 4.6 * 4.6;
	private static final double STOP_FOLLOW_DIST_SQ = 2.8 * 2.8;
	private static final double FAR_FOLLOW_DIST_SQ = 12.0 * 12.0;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.SOCIAL;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		CompanionView view = ctx.companion();
		if (view.mind().stance() == CompanionStance.STAY) {
			return ImpulseScore.NONE;
		}
		if (!view.social().isOwnerOnline() || !view.social().isOwnerInSameDimension()) {
			return ImpulseScore.NONE;
		}
		double distSq = view.social().distanceToOwnerSq();
		boolean mustExitWaterOrScaffold = view.isStandingOnOwnScaffold()
				|| (view.body().isInWater() && !view.social().isOwnerInWater());
		double startDistSq = view.isOwnerRunning() ? (3.5 * 3.5) : START_FOLLOW_DIST_SQ;

		if (mustExitWaterOrScaffold && distSq > 1.5 * 1.5) {
			return ImpulseScore.of(0.76, 16, 0, "exit_water_or_scaffold");
		}
		if (distSq > FAR_FOLLOW_DIST_SQ) {
			return ImpulseScore.of(0.82, 20, 0, "owner_far");
		}
		if (distSq > startDistSq) {
			return ImpulseScore.of(0.68, 16, 0, "follow_owner");
		}
		// Keep finishing an in-progress follow smoothly down to the comfortable stop radius (2.8 blocks)
		if (view.motor().isNavigating() && distSq > STOP_FOLLOW_DIST_SQ) {
			return ImpulseScore.of(0.62, 12, 0, "finish_follow");
		}
		return ImpulseScore.NONE;
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new FollowOwnerNode();
	}
}
