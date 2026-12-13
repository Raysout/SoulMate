package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

/**
 * Proactive care impulse: notices when the owner is hurt or hungry, approaches them,
 * faces them cleanly (Look-Before-Act), and shares 1 edible item from the companion's bag.
 */
public final class CareForOwnerImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("care_for_owner");
	private static final double MAX_CARE_DIST_SQ = 16.0 * 16.0;
	private static final double TOSS_DIST_SQ = 2.8 * 2.8;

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
		if (!situation.ownerNeedsFood() || situation.hostileNearOwner()) {
			return ImpulseScore.NONE;
		}
		if (situation.ownerDistanceSq() > MAX_CARE_DIST_SQ) {
			return ImpulseScore.NONE;
		}
		if (ctx.companion().bag().edibleCount() <= 0) {
			return ImpulseScore.NONE;
		}
		double urgency = situation.isOwnerLowHealth() ? 0.82 : 0.74;
		return ImpulseScore.of(urgency, 24, 300, situation.isOwnerLowHealth() ? "owner_low_hp" : "owner_hungry");
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new ShareFoodNode();
	}

	private static final class ShareFoodNode implements BtNode {
		private static final long TIMEOUT_TICKS = 140L;
		private long startedAt = Long.MIN_VALUE;

		@Override
		public BtStatus tick(BtContext ctx) {
			var social = ctx.companion().social();
			var body = ctx.companion().body();
			var motor = ctx.companion().motor();
			var bag = ctx.companion().bag();
			var mind = ctx.companion().mind();

			if (!social.isOwnerOnline() || !social.isOwnerInSameDimension() || bag.edibleCount() <= 0) {
				motor.stop();
				return BtStatus.FAILURE;
			}
			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			} else if (now - startedAt >= TIMEOUT_TICKS) {
				motor.stop();
				return BtStatus.FAILURE;
			}

			if (social.distanceToOwnerSq() > TOSS_DIST_SQ) {
				motor.navigateToOwner(1.12);
				return BtStatus.RUNNING;
			}

			motor.stop();
			if (!body.focusWorldAction(social.ownerX(), social.ownerEyeY(), social.ownerZ())) {
				return BtStatus.RUNNING;
			}

			String favoriteFood = mind.query().favoriteOwnerFood().orElse("");
			int shared = !favoriteFood.isBlank() ? bag.transferMatchingItemsToOwner(favoriteFood, 1) : 0;
			if (shared <= 0) {
				shared = bag.transferMatchingItemsToOwner("food", 1);
			}
			if (shared <= 0) {
				return BtStatus.FAILURE;
			}
			body.swingHand();
			body.emitEmote(CompanionEmote.HAPPY_HEART);
			social.playVoice(VoiceEvent.AGREE);
			social.notifyOwnerLocalized("message.soulmate.care_food");
			mind.adjustTrust(1.0f);
			mind.adjustMood(0.06f);
			mind.driftPersonality(0.0f, 0.0f, 0.005f, 0.0f, 0.005f);
			mind.recordMemory(MemoryEvent.of(
					MemoryEventType.CARED_FOR_OWNER,
					"shared_food",
					now,
					6));
			return BtStatus.SUCCESS;
		}

		@Override
		public void onStop(BtContext ctx) {
			startedAt = Long.MIN_VALUE;
			ctx.companion().motor().stop();
		}
	}
}
