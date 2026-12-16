package com.soulmate;

import com.soulmate.ai.bt.engine.Blackboard;
import com.soulmate.ai.mind.EpisodicMemory;
import com.soulmate.ai.mind.RelationshipMemory;
import com.soulmate.ai.mind.impulse.StayNearAnchorImpulse;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtBlackboard;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.skill.SkillEffectSpec;
import com.soulmate.api.skill.SkillNodeDefinition;
import com.soulmate.api.view.MindControl;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.anim.CompanionAnimState;
import com.soulmate.core.dialogue.OfflineFallbackProvider;
import com.soulmate.core.skill.CoreSkillEffects;
import com.soulmate.core.skill.SkillComponent;
import com.soulmate.registry.SkillEffectRegistry;
import com.soulmate.registry.SkillRegistry;
import com.soulmate.testutil.BaseStubCompanionView;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Stage 11 regression tests covering Global Audit P1/P2 fixes (#1-#9) and SoulMateConfig v2 migration.
 */
class Stage11AuditHotfixesAndConfigV2Test {

	@AfterEach
	void tearDown() {
		SoulMateConfig.setForTesting(SoulMateConfig.DEFAULTS);
		CompanionAnimState.clearAll();
	}

	@Test
	void fix1_guiDollAnimStateIsIsolatedFromWorldEntity() {
		CompanionAnimState world = CompanionAnimState.getOrCreate(42);
		CompanionAnimState guiDoll = CompanionAnimState.getOrCreate(-(42 + 100_000));
		assertNotSame(world, guiDoll);

		world.update(new CompanionAnimState.Inputs(10f, 0.25f, 0f, 0f, true, false, true, 0f, 0f, ExpressionState.DEFAULT));
		world.update(new CompanionAnimState.Inputs(15f, 0.25f, 0f, 60f, true, false, true, 0f, 0f, ExpressionState.DEFAULT));
		guiDoll.update(new CompanionAnimState.Inputs(10f, 0f, 0f, 0f, true, false, false, 0f, 0f, ExpressionState.DEFAULT));
		guiDoll.update(new CompanionAnimState.Inputs(15f, 0f, 0f, 0f, true, false, false, 0f, 0f, ExpressionState.DEFAULT));

		assertTrue(world.walkWeight() > 0.2f);
		assertEquals(0.0f, guiDoll.walkWeight(), 0.001f);
		assertEquals(0.0f, guiDoll.turnBank(), 0.001f);
	}

	@Test
	void fix2_waypointGotoTargetsExactYAndCompletesLongWalkBeyond120Ticks() {
		BlockPos3i target = new BlockPos3i(50, 64, 0);
		int[] observedTargetY = {Integer.MIN_VALUE};
		double[] posX = {0.0};

		BaseStubCompanionView view = new BaseStubCompanionView() {
			@Override public double x() { return posX[0]; }
			@Override public double y() { return 64.0; }
			@Override public double z() { return 0.0; }
			@Override
			public PathStepStatus stepAStarToBlock(int x, int y, int z, double reach, double speed, boolean los, boolean leaves, boolean modify) {
				observedTargetY[0] = y;
				posX[0] += 0.35; // steady progress: ~143 ticks to reach 50 blocks (> old 120t flat timeout!)
				return Math.abs(x - posX[0]) <= 2.0 ? PathStepStatus.ARRIVED : PathStepStatus.MOVING;
			}
			@Override
			public MindControl mind() {
				return new MindControl() {
					@Override public CompanionStance stance() { return CompanionStance.STAY; }
					@Override public Optional<BlockPos3i> stayAnchor() { return Optional.of(target); }
					@Override public WorldSituation situation() { return WorldSituation.EMPTY; }
					@Override public void updateSituation(WorldSituation s) {}
					@Override public MindState state() { return MindState.DEFAULT; }
					@Override public void adjustMood(float delta) {}
					@Override public void adjustTrust(float delta) {}
					@Override public void adjustEnergy(float delta) {}
					@Override public EpisodicMemoryView memory() { return new EpisodicMemory(); }
					@Override public void recordMemory(MemoryEvent event) {}
				};
			}
		};

		Blackboard bb = new Blackboard();
		bb.set(StayNearAnchorImpulse.KEY_PENDING_ANCHOR_ARRIVAL, Boolean.TRUE, 1200L);
		StayNearAnchorImpulse impulse = new StayNearAnchorImpulse();

		BtContext initCtx = testCtx(view, bb, 0L);
		assertTrue(impulse.evaluate(initCtx, WorldSituation.EMPTY, MindState.DEFAULT, new EpisodicMemory()).score() > 0.8);

		BtNode node = impulse.createNode(initCtx);
		BtStatus last = BtStatus.RUNNING;
		for (long t = 1; t <= 180; t++) {
			last = node.tick(testCtx(view, bb, t));
			if (last != BtStatus.RUNNING) {
				break;
			}
		}
		assertEquals(BtStatus.SUCCESS, last, "Long walk > 120 ticks should succeed when making steady progress");
		assertEquals(64, observedTargetY[0], "Should target exact anchor.y(), not anchor.y() + 1");
		assertTrue(bb.get(StayNearAnchorImpulse.KEY_PENDING_ANCHOR_ARRIVAL, 200L).isEmpty());
	}

	@Test
	void fix3_relationshipMemoryMarksDirtyEvenAtMaxGratitude() {
		RelationshipMemory mem = new RelationshipMemory();
		mem.adjustGratitude(100.0f);
		assertTrue(mem.consumeDirty());
		assertEquals(100.0f, mem.gratitude(), 0.001f);

		mem.rememberGift("minecraft:poppy");
		assertTrue(mem.consumeDirty(), "rememberGift must mark dirty even when gratitude is saturated at 100");

		mem.onMemoryEvent(MemoryEvent.of(MemoryEventType.GREETED_OWNER, "hi", 10L, 1));
		assertTrue(mem.consumeDirty(), "sharedRituals++ must mark dirty even when gratitude is saturated at 100");
	}

	@Test
	void fix6_skillComponentInvalidatesCacheOnRegistryReload() {
		SkillEffectRegistry effects = new SkillEffectRegistry();
		for (var eff : CoreSkillEffects.defaults()) {
			effects.register(eff);
		}
		SkillRegistry skills = new SkillRegistry();
		Identifier skillId = SoulMateMod.id("test_swift");
		Identifier branchId = SoulMateMod.id("gathering");
		SkillNodeDefinition v1 = new SkillNodeDefinition(
				skillId, branchId, 1, 1, List.of(), "minecraft:iron_pickaxe",
				List.of(new SkillEffectSpec(SoulMateMod.id("break_speed"), 0.15)));
		skills.replaceDatapackSkills(Map.of(skillId, v1));

		SkillComponent comp = new SkillComponent();
		assertTrue(comp.unlock(v1));
		assertEquals(1.15f, comp.modifiers(effects, skills).breakSpeedMultiplier(), 0.001f);

		// Simulate /reload changing skill bonus from +15% to +35%
		SkillNodeDefinition v2 = new SkillNodeDefinition(
				skillId, branchId, 1, 1, List.of(), "minecraft:iron_pickaxe",
				List.of(new SkillEffectSpec(SoulMateMod.id("break_speed"), 0.35)));
		skills.replaceDatapackSkills(Map.of(skillId, v2));
		assertEquals(1.35f, comp.modifiers(effects, skills).breakSpeedMultiplier(), 0.001f);
	}

	@Test
	void fix8_offlineProviderLocalizesPartnerAndBestFriendBondTiersInRussian() {
		OfflineFallbackProvider offline = new OfflineFallbackProvider();
		DialogueContext partnerCtx = new DialogueContext(
				"Luna", "Alex", "soulmate:female", "balanced", "", "", "PARTNER", "",
				Set.of(), List.of(), List.of(), List.of(), "Как дела?", "ru");
		DialogueResponse r1 = offline.respond(partnerCtx);
		assertTrue(r1.replyText().contains("Напарник"), "Expected localized PARTNER, got: " + r1.replyText());

		DialogueContext bestCtx = new DialogueContext(
				"Luna", "Alex", "soulmate:female", "balanced", "", "", "BEST_FRIEND", "",
				Set.of(), List.of(), List.of(), List.of(), "Как дела?", "ru");
		DialogueResponse r2 = offline.respond(bestCtx);
		assertTrue(r2.replyText().contains("Лучший друг"), "Expected localized BEST_FRIEND, got: " + r2.replyText());
	}

	@Test
	void fix9_configV2MigratesLegacyV1AndSupportsZeroAndNonBlankEndpoints(@TempDir Path dir) throws Exception {
		Path cfgFile = dir.resolve("soulmate.json");
		// Legacy v1 flat JSON with blank endpoint and custom values
		String v1Json = """
				{
				  "astarMaxNodes": 1500,
				  "hungerEnabled": false,
				  "aiMode": "offline",
				  "aiLocalEndpoint": "   ",
				  "exploreSearchRadius": 0
				}
				""";
		Files.writeString(cfgFile, v1Json, StandardCharsets.UTF_8);

		SoulMateConfig loaded = SoulMateConfig.loadOrCreate(cfgFile);
		assertEquals(1500, loaded.astarMaxNodes());
		assertFalse(loaded.hungerEnabled());
		assertEquals("offline", loaded.aiMode());
		assertEquals(0, loaded.exploreSearchRadius());
		assertFalse(loaded.aiLocalEndpoint().isBlank(), "Blank endpoint must fall back to default URL");
		assertTrue(loaded.progressionAndCoop().zeroStartProgressionEnabled());
		assertTrue(loaded.personalityAndEmotions().emotionsEnabled());
		assertTrue(loaded.reactions().environmentReactionsEnabled());
		assertTrue(loaded.interactionsAndAnim().tactileLmbInteractionsEnabled());

		// Rewritten file must now contain v2 schema sections
		String saved = Files.readString(cfgFile, StandardCharsets.UTF_8);
		assertTrue(saved.contains("\"schemaVersion\": 2"));
		assertTrue(saved.contains("\"progressionAndCoop\""));
		assertTrue(saved.contains("\"personalityAndEmotions\""));
		assertTrue(saved.contains("\"reactions\""));

		// Verify 0.0 multiplier is preserved (not reset to fallback)
		SoulMateConfig.ProgressionAndCoopConfig zeroXp = new SoulMateConfig.ProgressionAndCoopConfig(
				true, 0.0, 0.0, true, true, true, 1.0, true, true);
		assertEquals(0.0, zeroXp.observationalXpMultiplier(), 0.0001);
		assertEquals(0.0, zeroXp.practiceXpMultiplier(), 0.0001);
	}

	private static BtContext testCtx(CompanionView view, BtBlackboard bb, long time) {
		return new BtContext() {
			@Override public CompanionView companion() { return view; }
			@Override public BtBlackboard blackboard() { return bb; }
			@Override public long gameTime() { return time; }
			@Override public long deltaTicks() { return 1L; }
		};
	}
}
