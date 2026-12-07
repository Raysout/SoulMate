package com.soulmate.core.mechanics;

import com.soulmate.SoulMateMod;
import com.soulmate.api.CompanionView;
import com.soulmate.api.mind.CompanionMechanic;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

/**
 * Stateless companion hunger &amp; natural regeneration mechanic (runs every 10 ticks = 0.5 s).
 * Adds mild exhaustion from movement/work, naturally regenerates HP at high food ({@code >= 18}),
 * and reflects hunger through the semantic {@link ExpressionMood#HUNGRY} channel without ever starving the companion to death.
 */
public final class HungerMechanic implements CompanionMechanic {
	public static final Identifier ID = SoulMateMod.id("hunger");
	private static final int INTERVAL_TICKS = 10;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int intervalTicks() {
		return INTERVAL_TICKS;
	}

	@Override
	public void tick(CompanionView view, long gameTime) {
		if (!SoulMateConfig.current().hungerEnabled()) {
			return;
		}
		var body = view.body();
		double speed = body.horizontalSpeed();
		boolean working = view.orders().activeTask().isPresent()
				|| view.mind().situation().hostileNearOwner();

		float exhaustion = (float) (speed * 0.045) + (working ? 0.012f : 0.002f);
		if (exhaustion > 0.0f) {
			body.addExhaustion(exhaustion);
		}

		CompanionVitals vitals = body.vitals();

		// Natural regeneration at >= 18 food (every 40 ticks -> +1.0 HP + 0.6 exhaustion)
		if (vitals.canRegenerateHealth()
				&& body.health() < body.maxHealth()
				&& ((gameTime / INTERVAL_TICKS) % 4L == 0L)) {
			body.heal(1.0f);
			body.addExhaustion(0.6f);
		}

		// Express hunger through semantic mood channel without clobbering other emotional tones
		ExpressionMood currentMood = body.expressionState().mood();
		if (vitals.isVeryHungry()) {
			if (currentMood == ExpressionMood.CALM || currentMood == ExpressionMood.SLEEPY) {
				body.setExpressionMood(ExpressionMood.HUNGRY);
			}
		} else if (vitals.foodLevel() >= 10 && currentMood == ExpressionMood.HUNGRY) {
			body.setExpressionMood(ExpressionMood.CALM);
		}
	}
}
