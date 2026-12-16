package com.soulmate.mind;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.ai.mind.reaction.ReactionArbiter;
import com.soulmate.ai.mind.reaction.ReactionHistoryMemory;
import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.reaction.ReactionDomain;
import com.soulmate.api.mind.reaction.ReactionRuleDefinition;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.reaction.ReactionDatapackLoader;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class Stage14ReactionsTest {

	@Test
	void builtinPacksContainAtLeast107EnvironmentAnd76PlayerReactionsWithFullEnRuParity() throws Exception {
		List<ReactionRuleDefinition> envRules = ReactionDatapackLoader.loadBuiltinFromClasspath(ReactionDomain.ENVIRONMENT);
		List<ReactionRuleDefinition> plrRules = ReactionDatapackLoader.loadBuiltinFromClasspath(ReactionDomain.PLAYER);

		assertTrue(envRules.size() >= 107, "Expected >= 107 environment reactions, got " + envRules.size());
		assertTrue(plrRules.size() >= 76, "Expected >= 76 player reactions, got " + plrRules.size());

		JsonObject enJson = loadLang("assets/soulmate/lang/en_us.json");
		JsonObject ruJson = loadLang("assets/soulmate/lang/ru_ru.json");
		assertEquals(enJson.size(), ruJson.size(), "en_us.json and ru_ru.json must have exact key parity");

		for (ReactionRuleDefinition r : envRules) {
			assertTrue(enJson.has(r.thoughtKey()), "Missing EN thoughtKey: " + r.thoughtKey());
			assertTrue(ruJson.has(r.thoughtKey()), "Missing RU thoughtKey: " + r.thoughtKey());
		}
		for (ReactionRuleDefinition r : plrRules) {
			assertTrue(enJson.has(r.thoughtKey()), "Missing EN thoughtKey: " + r.thoughtKey());
			assertTrue(ruJson.has(r.thoughtKey()), "Missing RU thoughtKey: " + r.thoughtKey());
		}
	}

	@Test
	void reactionArbiterEnforcesThreeTierCooldownsCombatSuppressionQuietModeAndRingBuffer() {
		ReactionHistoryMemory history = new ReactionHistoryMemory();
		ReactionArbiter arbiter = history.arbiter();
		var cfg = SoulMateConfig.ReactionsConfig.DEFAULTS;

		ReactionRuleDefinition ambient = new ReactionRuleDefinition(
				Identifier.fromNamespaceAndPath("soulmate", "env/test/ambient"),
				ReactionDomain.ENVIRONMENT, "weather_sky", "env/test/ambient",
				40, 1000, 1.0f, "NOD", "GREETING", "reaction.soulmate.test", "joy", 0.1f, "", -1.0f);
		ReactionRuleDefinition critical = new ReactionRuleDefinition(
				Identifier.fromNamespaceAndPath("soulmate", "plr/test/critical"),
				ReactionDomain.PLAYER, "player_combat", "plr/test/critical",
				95, 200, 1.0f, "ALERT", "HURT", "reaction.soulmate.crit", "anxiety", 0.2f, "", -1.0f);

		// Suppressed in combat for ambient, allowed for T1 critical
		assertTrue(arbiter.tryTrigger(List.of(ambient), CharacterAxes.BALANCED, true, false, 100L, cfg).isEmpty());
		assertTrue(arbiter.tryTrigger(List.of(critical), CharacterAxes.BALANCED, true, false, 100L, cfg).isPresent());

		// Cutscene suppresses everything
		assertTrue(arbiter.tryTrigger(List.of(critical), CharacterAxes.BALANCED, false, true, 500L, cfg).isEmpty());

		// Per-rule cooldown blocks immediate repeat
		assertTrue(arbiter.tryTrigger(List.of(ambient), CharacterAxes.BALANCED, false, false, 500L, cfg).isPresent());
		assertTrue(arbiter.tryTrigger(List.of(ambient), CharacterAxes.BALANCED, false, false, 650L, cfg).isEmpty());

		// Quiet mode mutes voice while still recording visual reaction
		arbiter.setQuietMode(true);
		var quietFired = arbiter.tryTrigger(List.of(critical), CharacterAxes.BALANCED, false, false, 900L, cfg);
		assertTrue(quietFired.isPresent());
		assertEquals("", quietFired.get().voiceEvent());

		// Ring buffer caps at 12 and UI JSON encodes quiet flag + items
		for (int i = 0; i < 15; i++) {
			ReactionRuleDefinition r = new ReactionRuleDefinition(
					Identifier.fromNamespaceAndPath("soulmate", "env/test/r" + i),
					ReactionDomain.ENVIRONMENT, "cat_" + i, "env/test/r" + i,
					50, 100, 1.0f, "NOD", "", "reaction.soulmate.r" + i, "", 0.0f, "", -1.0f);
			arbiter.tryTrigger(List.of(r), CharacterAxes.BALANCED, false, false, 2000L + i * 200L, cfg);
		}
		assertEquals(ReactionArbiter.RECENT_CAPACITY, arbiter.recentReactions().size());
		String uiJson = history.encodeUiSectionJson();
		assertTrue(uiJson.contains("\"quiet\":true"));
		assertTrue(uiJson.contains("\"items\""));
	}

	private static JsonObject loadLang(String path) throws Exception {
		try (var is = Stage14ReactionsTest.class.getClassLoader().getResourceAsStream(path)) {
			assertNotNull(is, "Missing lang resource: " + path);
			try (var reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
				return JsonParser.parseReader(reader).getAsJsonObject();
			}
		}
	}
}
