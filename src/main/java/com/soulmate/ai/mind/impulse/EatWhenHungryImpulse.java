package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

/**
 * Autonomous self-care impulse: eats food from the companion's own backpack when hungry ({@code foodLevel <= 14}),
 * keeping hunger topped up naturally outside of emergency combat/survival spikes.
 */
public final class EatWhenHungryImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("eat_when_hungry");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.SURVIVAL;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		if (situation.hostileNearOwner()) {
			return ImpulseScore.NONE;
		}
		CompanionVitals vitals = ctx.companion().body().vitals();
		if (!vitals.isHungry() || ctx.companion().bag().edibleCount() <= 0) {
			return ImpulseScore.NONE;
		}
		double score = vitals.isVeryHungry() ? 0.86 : (vitals.foodLevel() <= 10 ? 0.72 : 0.56);
		return ImpulseScore.of(score, 8, 60, "hungry_" + vitals.foodLevel());
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return c -> {
			var body = c.companion().body();
			var bag = c.companion().bag();
			boolean wasVeryHungry = body.vitals().isVeryHungry();
			c.companion().motor().stop();
			if (!bag.tryEatFood()) {
				return BtStatus.FAILURE;
			}
			c.companion().mind().adjustMood(0.05f);
			if (wasVeryHungry || body.expressionState().mood() == ExpressionMood.HUNGRY) {
				body.setExpressionMood(ExpressionMood.CALM);
				body.emitEmote(CompanionEmote.RELIEF);
			}
			return BtStatus.SUCCESS;
		};
	}
}
