package com.soulmate.mind;

import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.emotion.DialogueTone;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.api.mind.emotion.OrderRefusalReason;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Stage12EmotionAndPersonalityTest {

	@Test
	void twelveEmotionsCrossInhibitionAndAxisSensitivity() {
		assertEquals(12, EmotionType.values().length);

		EmotionPersonalityMemory mem = new EmotionPersonalityMemory();
		mem.setAxes(CharacterAxes.FIERCE_BRAVE);
		assertEquals(DialogueTone.FIERCE, mem.dialogueTone());

		mem.applyDelta(EmotionType.OFFENDED, 0.70f, "hit_by_owner");
		assertTrue(mem.get(EmotionType.OFFENDED) >= 0.65f);
		assertEquals(OrderRefusalReason.OFFENDED, mem.evaluateOrderRefusal(false));
		assertEquals(OrderRefusalReason.NONE, mem.evaluateOrderRefusal(true), "Emergency help is never refused");

		// Gratitude heals Offended
		mem.applyDelta(EmotionType.GRATITUDE, 0.80f, "apology_gift");
		assertTrue(mem.get(EmotionType.OFFENDED) < 0.65f);
		assertEquals(OrderRefusalReason.NONE, mem.evaluateOrderRefusal(false));
	}

	@Test
	void burnoutAndHomeRecoveryCycle() {
		EmotionPersonalityMemory mem = new EmotionPersonalityMemory();
		mem.setAxes(CharacterAxes.SHY_CURIOUS);
		assertEquals(DialogueTone.SHY, mem.dialogueTone());

		mem.applyDelta(EmotionType.DEPRESSION, 0.75f, "overwork");
		assertEquals(OrderRefusalReason.BURNOUT_DEPRESSION, mem.evaluateOrderRefusal(false));

		// Rest at home recovers depression & burnout
		for (int i = 0; i < 15; i++) {
			mem.tickDecay(1.0f, true, true, true);
		}
		assertTrue(mem.get(EmotionType.DEPRESSION) < 0.70f);
		assertEquals(OrderRefusalReason.NONE, mem.evaluateOrderRefusal(false));
	}

	@Test
	void persistenceRoundTripAndUiSectionJson() {
		EmotionPersonalityMemory mem = new EmotionPersonalityMemory();
		mem.setAxes(CharacterAxes.ENERGETIC_HELPER);
		assertEquals(DialogueTone.ENERGETIC, mem.dialogueTone());
		mem.applyDelta(EmotionType.PRIDE, 0.60f, "diamond_found");
		mem.addBurnout(0.25f);

		String encoded = mem.encode();
		EmotionPersonalityMemory restored = new EmotionPersonalityMemory();
		restored.decode(encoded);
		assertEquals(mem.axes(), restored.axes());
		assertEquals(mem.get(EmotionType.PRIDE), restored.get(EmotionType.PRIDE), 0.001f);
		assertEquals(mem.burnout(), restored.burnout(), 0.001f);

		String uiJson = restored.encodeUiSectionJson();
		assertTrue(uiJson.contains("\"tone\":\"energetic\""));
		assertTrue(uiJson.contains("\"pride\""));
	}
}
