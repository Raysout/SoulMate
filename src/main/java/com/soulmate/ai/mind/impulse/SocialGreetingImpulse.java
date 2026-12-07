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
 * Social impulse: responds warmly to the owner's classic Minecraft double-crouch (Shift-Shift) greeting
 * by facing the owner, replying with a double-crouch wave, greeting voice, heart particles, and trust growth.
 */
public final class SocialGreetingImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("social_greeting");
	private static final double MAX_GREET_DIST_SQ = 7.0 * 7.0;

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
		if (!situation.ownerPresent() || !situation.ownerCrouchGreeting() || situation.hostileNearOwner()) {
			return ImpulseScore.NONE;
		}
		if (situation.ownerDistanceSq() > MAX_GREET_DIST_SQ) {
			return ImpulseScore.NONE;
		}
		return ImpulseScore.of(0.84, 18, 160, "owner_shift_greeting");
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new GreetNode();
	}

	private static final class GreetNode implements BtNode {
		private static final long HOLD_TICKS = 18L;
		private boolean greeted = false;
		private long startedAt = Long.MIN_VALUE;

		@Override
		public BtStatus tick(BtContext ctx) {
			var body = ctx.companion().body();
			var social = ctx.companion().social();
			var mind = ctx.companion().mind();
			if (!social.isOwnerOnline() || !social.isOwnerInSameDimension()) {
				return BtStatus.FAILURE;
			}
			ctx.companion().motor().stop();
			if (!greeted) {
				if (!body.focusWorldAction(social.ownerX(), social.ownerEyeY(), social.ownerZ())) {
					return BtStatus.RUNNING;
				}
				mind.consumeOwnerCrouchGreeting();
				body.emitEmote(CompanionEmote.GREET_CROUCH);
				social.playVoice(VoiceEvent.GREETING);
				mind.adjustTrust(1.5f);
				mind.adjustMood(0.10f);
				mind.driftPersonality(0.0f, 0.0f, 0.005f, 0.005f, 0.0f);
				mind.recordMemory(MemoryEvent.of(
						MemoryEventType.GREETED_OWNER,
						"shift_greeting",
						ctx.gameTime(),
						5));
				greeted = true;
				startedAt = ctx.gameTime();
				return BtStatus.RUNNING;
			}
			body.lookAt(social.ownerX(), social.ownerEyeY(), social.ownerZ());
			return (ctx.gameTime() - startedAt >= HOLD_TICKS) ? BtStatus.SUCCESS : BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			greeted = false;
			startedAt = Long.MIN_VALUE;
			ctx.companion().body().setCrouching(false);
		}
	}
}
