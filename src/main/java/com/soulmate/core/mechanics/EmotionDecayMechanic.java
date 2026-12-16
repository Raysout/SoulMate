package com.soulmate.core.mechanics;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.api.CompanionView;
import com.soulmate.api.mind.CompanionMechanic;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.emotion.EmotionType;
import net.minecraft.resources.Identifier;

/**
 * Periodic 40-tick mechanic driving {@link EmotionPersonalityMemory} decay, burnout recovery,
 * and syncing dominant emotion into {@link ExpressionMood} for facial/animation cadence.
 */
public final class EmotionDecayMechanic implements CompanionMechanic {
	public static final Identifier ID = SoulMateMod.id("emotion_decay");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int intervalTicks() {
		return 40;
	}

	@Override
	public void tick(CompanionView view, long gameTime) {
		EmotionPersonalityMemory mem = view.mind().memories().get(EmotionPersonalityMemory.TYPE);
		boolean ownerNearby = view.social().isOwnerOnline()
				&& view.social().isOwnerInSameDimension()
				&& view.social().distanceToOwnerSq() <= 24.0 * 24.0;
		boolean idle = view.orders().activeTask().isEmpty() && view.orders().activeRequest().isEmpty();
		boolean atHome = view.mind().spatialMemory().homeAnchor()
				.map(h -> {
					double dx = h.x() - view.x();
					double dz = h.z() - view.z();
					return dx * dx + dz * dz <= 16.0 * 16.0;
				})
				.orElse(false);

		mem.tickDecay(1.0f, atHome, ownerNearby, idle);

		// Mirror dominant emotion into synced ExpressionMood for Stage 9 breathing/posture cadence
		EmotionType dom = mem.dominantEmotion();
		ExpressionMood mapped = switch (dom) {
			case JOY, PLAYFULNESS, AFFECTION, GRATITUDE, PRIDE -> ExpressionMood.HAPPY;
			case ANXIETY, ANGER, OFFENDED -> ExpressionMood.WORRIED;
			case SADNESS, DEPRESSION, LONELINESS -> ExpressionMood.SLEEPY;
			case CURIOSITY -> ExpressionMood.FOCUSED;
		};
		view.body().setExpressionMood(mapped);
	}
}
