package com.soulmate.interaction;

import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.api.interaction.CompanionHitZone;
import com.soulmate.api.interaction.CompanionInteractionDefinition;
import com.soulmate.api.interaction.InteractionKind;
import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.core.interaction.CompanionHitZoneResolver;
import com.soulmate.core.interaction.InteractionDirector;
import com.soulmate.registry.CompanionInteractionRegistry;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

final class Stage17InteractionsTest {

	@Test
	void twelveBuiltinInteractionsCover4TactileAnd8Cutscenes() {
		var defaults = CompanionInteractionRegistry.builtinDefaults();
		assertEquals(12, defaults.size());
		long tactile = defaults.stream().filter(d -> d.kind() == InteractionKind.TACTILE).count();
		long cutscenes = defaults.stream().filter(d -> d.kind() == InteractionKind.CUTSCENE).count();
		assertEquals(4, tactile);
		assertEquals(8, cutscenes);
	}

	@Test
	void hitZoneResolverClassifiesAllFourTactileBodyZones() {
		assertEquals(CompanionHitZone.HEAD_TOP, CompanionHitZoneResolver.classify(1.65, 1.8, 0.1, 0.02));
		assertEquals(CompanionHitZone.HAIR_BACK, CompanionHitZoneResolver.classify(1.42, 1.8, -0.12, 0.05));
		assertEquals(CompanionHitZone.CHEEK, CompanionHitZoneResolver.classify(1.42, 1.8, 0.10, 0.14));
		assertEquals(CompanionHitZone.SHOULDER, CompanionHitZoneResolver.classify(1.18, 1.8, 0.05, 0.22));
		assertEquals(CompanionHitZone.TORSO, CompanionHitZoneResolver.classify(0.85, 1.8, 0.05, 0.05));

		assertEquals(Optional.of(CompanionInteractionDefinition.PET_HEAD),
				CompanionHitZoneResolver.tactileInteractionFor(CompanionHitZone.HEAD_TOP));
		assertEquals(Optional.of(CompanionInteractionDefinition.RUFFLE_HAIR),
				CompanionHitZoneResolver.tactileInteractionFor(CompanionHitZone.HAIR_BACK));
		assertEquals(Optional.of(CompanionInteractionDefinition.PINCH_CHEEK),
				CompanionHitZoneResolver.tactileInteractionFor(CompanionHitZone.CHEEK));
		assertEquals(Optional.of(CompanionInteractionDefinition.PAT_SHOULDER),
				CompanionHitZoneResolver.tactileInteractionFor(CompanionHitZone.SHOULDER));
		assertTrue(CompanionHitZoneResolver.tactileInteractionFor(CompanionHitZone.TORSO).isEmpty());
	}

	@Test
	void interactionDirectorAppliesPersonalityAwareEmotionalEffects() {
		EmotionPersonalityMemory emo = new EmotionPersonalityMemory();

		// Apologize heals OFFENDED & ANGER
		emo.applyDelta(EmotionType.OFFENDED, 0.80f, "test");
		emo.applyDelta(EmotionType.ANGER, 0.60f, "test");
		var apol = InteractionDirector.applyEmotionalEffect(CompanionInteractionDefinition.APOLOGIZE, emo);
		assertEquals("feedback.soulmate.apologize", apol.translationKey());
		assertTrue(emo.get(EmotionType.OFFENDED) < 0.40f);
		assertTrue(emo.get(EmotionType.ANGER) < 0.30f);

		// Cheer up & sit by campfire heal SADNESS & DEPRESSION
		emo.applyDelta(EmotionType.SADNESS, 0.70f, "test");
		emo.applyDelta(EmotionType.DEPRESSION, 0.70f, "test");
		InteractionDirector.applyEmotionalEffect(CompanionInteractionDefinition.CHEER_UP, emo);
		InteractionDirector.applyEmotionalEffect(CompanionInteractionDefinition.SIT_BY_CAMPFIRE, emo);
		assertTrue(emo.get(EmotionType.SADNESS) < 0.25f);
		assertTrue(emo.get(EmotionType.DEPRESSION) < 0.20f);

		// Pinch cheek on shy companion produces shy blushing feedback
		EmotionPersonalityMemory shyEmo = new EmotionPersonalityMemory();
		shyEmo.setAxes(new CharacterAxes(0.4f, -0.3f, -0.6f, 0.2f));
		var shyFeedback = InteractionDirector.applyEmotionalEffect(CompanionInteractionDefinition.PINCH_CHEEK, shyEmo);
		assertEquals("feedback.soulmate.pinch_cheek_shy", shyFeedback.translationKey());

		// Hug boosts AFFECTION and lowers LONELINESS
		emo.applyDelta(EmotionType.LONELINESS, 0.60f, "test");
		float prevAff = emo.get(EmotionType.AFFECTION);
		InteractionDirector.applyEmotionalEffect(CompanionInteractionDefinition.HUG, emo);
		assertTrue(emo.get(EmotionType.AFFECTION) > prevAff);
		assertTrue(emo.get(EmotionType.LONELINESS) < 0.35f);
	}
}
