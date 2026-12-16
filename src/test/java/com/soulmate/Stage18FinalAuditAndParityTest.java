package com.soulmate;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.ai.mind.progression.BranchProgressionMemory;
import com.soulmate.ai.mind.reaction.ReactionArbiter;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.api.mind.progression.ObservationEvent;
import com.soulmate.api.mind.reaction.ReactionDomain;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.anim.CompanionAnimState;
import com.soulmate.core.anim.CompanionAnimationClipRegistry;
import com.soulmate.core.anim.PoseBuffer;
import com.soulmate.core.anim.ProceduralAnimationEngine;
import com.soulmate.core.dialogue.nlu.CompositionalNluEngine;
import com.soulmate.core.reaction.ReactionDatapackLoader;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class Stage18FinalAuditAndParityTest {

	@Test
	void enUsAndRuRuHave100PercentKeyParityAndZeroBlankValues() throws Exception {
		JsonObject en = loadJson("assets/soulmate/lang/en_us.json");
		JsonObject ru = loadJson("assets/soulmate/lang/ru_ru.json");

		Set<String> enKeys = new HashSet<>(en.keySet());
		Set<String> ruKeys = new HashSet<>(ru.keySet());

		Set<String> missingInRu = new HashSet<>(enKeys);
		missingInRu.removeAll(ruKeys);
		Set<String> missingInEn = new HashSet<>(ruKeys);
		missingInEn.removeAll(enKeys);

		assertTrue(missingInRu.isEmpty(), "Keys missing in ru_ru.json: " + missingInRu);
		assertTrue(missingInEn.isEmpty(), "Keys missing in en_us.json: " + missingInEn);
		assertTrue(enKeys.size() >= 650, "Expected >= 650 localized keys after Chapter 2, got " + enKeys.size());

		for (String k : enKeys) {
			assertFalse(en.get(k).getAsString().isBlank(), "Blank EN value for key: " + k);
			assertFalse(ru.get(k).getAsString().isBlank(), "Blank RU value for key: " + k);
		}
	}

	@Test
	void twentyCompanionChapter2FullStackBenchmarkStaysWellUnderFrameBudget() {
		CompanionAnimationClipRegistry.registerDefaults();
		var envRules = ReactionDatapackLoader.loadBuiltinFromClasspath(ReactionDomain.ENVIRONMENT);
		int companions = 20;
		CompanionAnimState[] anims = new CompanionAnimState[companions];
		EmotionPersonalityMemory[] emos = new EmotionPersonalityMemory[companions];
		BranchProgressionMemory[] progs = new BranchProgressionMemory[companions];
		ReactionArbiter[] arbiters = new ReactionArbiter[companions];
		PoseBuffer pose = new PoseBuffer();
		var reactCfg = SoulMateConfig.ReactionsConfig.DEFAULTS;

		for (int i = 0; i < companions; i++) {
			anims[i] = new CompanionAnimState();
			emos[i] = new EmotionPersonalityMemory();
			progs[i] = new BranchProgressionMemory();
			arbiters[i] = new ReactionArbiter();
		}

		// Warmup
		for (int t = 0; t < 5; t++) {
			for (int i = 0; i < companions; i++) {
				var in = new CompanionAnimState.Inputs(t, 0.15f, 0f, t * 2f, true, false, false, 0f, 0f, ExpressionState.DEFAULT);
				anims[i].update(in);
				ProceduralAnimationEngine.evaluate(anims[i], in, pose);
			}
		}

		int ticks = 100;
		long startNanos = System.nanoTime();
		for (int t = 10; t < 10 + ticks; t++) {
			for (int i = 0; i < companions; i++) {
				var in = new CompanionAnimState.Inputs(t, 0.18f, 0f, t * 3f, true, false, false, 0f, 0f, ExpressionState.DEFAULT);
				anims[i].update(in);
				ProceduralAnimationEngine.evaluate(anims[i], in, pose);
				if (t % 20 == 0) {
					emos[i].tickDecay(1.0f, true, false, false);
					progs[i].recordObservation(new ObservationEvent(
							LifeBranchDefinition.LUMBERJACK, "chop_log", 2.0f, new BlockPos3i(i, 64, t), t, false));
					arbiters[i].tryTrigger(envRules.subList(0, 3), CharacterAxes.BALANCED, false, false, t, reactCfg);
				}
			}
		}
		// Include NLU check in benchmark
		assertTrue(CompositionalNluEngine.parse("пожалуйста накопай 16 железной руды").isRecognized());

		double avgTickMsFor20 = ((System.nanoTime() - startNanos) / 1_000_000.0) / ticks;
		assertTrue(avgTickMsFor20 < 3.0,
				"20 companions full Chapter 2 tick should average < 3.0 ms, was " + avgTickMsFor20 + " ms");
	}

	private static JsonObject loadJson(String path) throws Exception {
		try (var is = Stage18FinalAuditAndParityTest.class.getClassLoader().getResourceAsStream(path)) {
			assertNotNull(is, "Missing resource: " + path);
			try (var r = new InputStreamReader(is, StandardCharsets.UTF_8)) {
				JsonElement el = JsonParser.parseReader(r);
				return el.getAsJsonObject();
			}
		}
	}
}
