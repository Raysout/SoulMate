package com.soulmate.skill;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.MemoryStore;
import com.soulmate.api.skill.SkillEffectSpec;
import com.soulmate.api.skill.SkillEffectType;
import com.soulmate.api.skill.SkillModifierAccumulator;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.api.skill.SkillNodeDefinition;
import com.soulmate.core.skill.CoreSkillEffects;
import com.soulmate.core.skill.SkillComponent;
import com.soulmate.core.skill.SkillEventBus;
import com.soulmate.registry.SkillEffectRegistry;
import com.soulmate.registry.SkillRegistry;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class Stage7SkillsTest {
	private static final List<String> BUILTIN_SKILL_FILES = List.of(
			"swift_hands", "keen_eye", "bountiful_harvest",
			"nimble_stride", "sure_footed", "wilderness_scout",
			"loyal_guard", "quick_responder", "soul_resonance"
	);

	private static SkillRegistry loadBuiltinSkills() throws Exception {
		SkillRegistry reg = new SkillRegistry();
		Map<Identifier, SkillNodeDefinition> parsed = new LinkedHashMap<>();
		for (String name : BUILTIN_SKILL_FILES) {
			String resPath = "/data/soulmate/soulmate/skills/" + name + ".json";
			try (InputStream is = Stage7SkillsTest.class.getResourceAsStream(resPath)) {
				assertNotNull(is, "Missing skill datapack JSON: " + resPath);
				JsonElement el = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8));
				Identifier id = SoulMateMod.id(name);
				SkillNodeDefinition def = SkillRegistry.parseJson(id, el.getAsJsonObject()).orElseThrow();
				parsed.put(id, def);
			}
		}
		reg.replaceDatapackSkills(parsed);
		return reg;
	}

	private static SkillEffectRegistry loadCoreEffects() {
		SkillEffectRegistry reg = new SkillEffectRegistry();
		for (SkillEffectType eff : CoreSkillEffects.defaults()) {
			reg.register(eff);
		}
		return reg;
	}

	@Test
	void allNineStarterSkillDatapackJsonsLoadCleanly() throws Exception {
		SkillRegistry skills = loadBuiltinSkills();
		assertEquals(9, skills.size());
		for (String name : BUILTIN_SKILL_FILES) {
			SkillNodeDefinition node = skills.get(SoulMateMod.id(name)).orElseThrow();
			assertFalse(node.effects().isEmpty(), "Skill should define at least one effect: " + name);
			for (Identifier pre : node.prerequisites()) {
				assertTrue(skills.get(pre).isPresent(), "Prerequisite must exist: " + pre);
			}
		}
	}

	@Test
	void xpCurvePrerequisitesAndModifiersWorkEndToEnd() throws Exception {
		SkillRegistry skills = loadBuiltinSkills();
		SkillEffectRegistry effects = loadCoreEffects();
		SkillComponent comp = new SkillComponent();

		assertEquals(1, comp.level());
		assertEquals(1, comp.availablePoints());

		SkillNodeDefinition tier1 = skills.get(SoulMateMod.id("swift_hands")).orElseThrow();
		SkillNodeDefinition tier2 = skills.get(SoulMateMod.id("keen_eye")).orElseThrow();
		SkillNodeDefinition tier3 = skills.get(SoulMateMod.id("bountiful_harvest")).orElseThrow();

		// Cannot unlock Tier 2 before Tier 1
		assertFalse(comp.canUnlock(tier2));
		assertTrue(comp.unlock(tier1));
		assertEquals(0, comp.availablePoints());

		// Award XP to gain 2 levels (100 + 150 = 250 XP)
		int gained = comp.addXp(260);
		assertEquals(2, gained);
		assertEquals(3, comp.level());
		assertEquals(10, comp.xp());
		assertEquals(2, comp.availablePoints());

		assertTrue(comp.unlock(tier2));
		assertTrue(comp.unlock(tier3));
		assertEquals(0, comp.availablePoints());
		assertTrue(comp.hasAllSkills(Set.of(tier1.id(), tier2.id(), tier3.id())));

		SkillModifierQuery mods = comp.modifiers(effects, skills);
		assertEquals(1.35f, mods.breakSpeedMultiplier(), 0.001f);
		assertEquals(4, mods.scanRadiusBonus());
		assertEquals(0.15f, mods.bonusDropChance(), 0.001f);
	}

	@Test
	void skillComponentPersistsThroughMemoryStoreIncludingRespawn() throws Exception {
		SkillRegistry skills = loadBuiltinSkills();
		MemoryStore store = new MemoryStore();
		SkillComponent comp = store.get(SkillComponent.TYPE);
		comp.addXp(120);
		assertTrue(comp.unlock(skills.get(SoulMateMod.id("nimble_stride")).orElseThrow()));

		Map<String, String> encoded = store.encodeAll(true);
		assertTrue(encoded.containsKey(SkillComponent.ID.toString()));

		MemoryStore restored = new MemoryStore();
		restored.loadEncoded(encoded, List.of(SkillComponent.TYPE));
		SkillComponent loaded = restored.get(SkillComponent.TYPE);
		assertEquals(2, loaded.level());
		assertEquals(20, loaded.xp());
		assertEquals(1, loaded.availablePoints());
		assertTrue(loaded.hasSkill(SoulMateMod.id("nimble_stride")));
	}

	@Test
	void customAddonEffectTypePlugsInWithoutModifyingSkillComponent() {
		SkillEffectRegistry effects = loadCoreEffects();
		Identifier customEffId = Identifier.fromNamespaceAndPath("testaddon", "turbo_leap");
		effects.register(new SkillEffectType() {
			@Override
			public Identifier id() {
				return customEffId;
			}

			@Override
			public void apply(double amount, SkillModifierAccumulator acc) {
				acc.addExtraSafeDropHeight((int) amount);
			}
		});

		SkillRegistry skills = new SkillRegistry();
		SkillNodeDefinition customNode = new SkillNodeDefinition(
				Identifier.fromNamespaceAndPath("testaddon", "acrobat"),
				Identifier.fromNamespaceAndPath("testaddon", "mobility"),
				1, 1, List.of(), "minecraft:slime_ball",
				List.of(new SkillEffectSpec(customEffId, 3)));
		skills.registerStatic(customNode);

		SkillComponent comp = new SkillComponent();
		assertTrue(comp.unlock(customNode));
		assertEquals(3, comp.modifiers(effects, skills).extraSafeDropHeight());

		String uiJson = SkillEventBus.encodeUiSectionJson(comp, skills.allSorted());
		assertTrue(uiJson.contains("testaddon:acrobat"));
		assertTrue(uiJson.contains("turbo_leap"));
	}
}
