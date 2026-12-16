package com.soulmate.mind;

import com.soulmate.ai.mind.MemoryStore;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.ai.mind.home.HomeAttachmentMemory;
import com.soulmate.ai.mind.home.HomeEvidenceEvaluator;
import com.soulmate.ai.mind.impulse.HomeComfortImpulse;
import com.soulmate.ai.mind.impulse.ProactiveCoopImpulse;
import com.soulmate.ai.mind.progression.BranchProgressionMemory;
import com.soulmate.ai.mind.progression.OwnerEngagementTracker;
import com.soulmate.ai.bt.engine.Blackboard;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtBlackboard;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MemoryStoreView;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.api.mind.home.HomeConfirmationState;
import com.soulmate.api.mind.home.HomeEvidence;
import com.soulmate.api.mind.progression.LearningMoment;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.api.mind.progression.ObservationEvent;
import com.soulmate.api.view.MindControl;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.progression.ProgressionAndHomeService;
import com.soulmate.registry.LifeBranchRegistry;
import com.soulmate.testutil.BaseStubCompanionView;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

final class Stage13BrainV3ProgressionAndHomeTest {

	@Test
	void eightDefaultLifeBranchesAreDefinedAndHaveMonotonicXpCurve() {
		var defaults = LifeBranchRegistry.builtinDefaults();
		assertEquals(8, defaults.size());
		for (LifeBranchDefinition def : defaults) {
			float lv0 = def.xpRequiredForNext(0);
			float lv1 = def.xpRequiredForNext(1);
			assertTrue(lv0 > 0.0f);
			assertTrue(lv1 > lv0);
			assertEquals(0.0f, def.xpRequiredForNext(def.maxLevel()));
		}
	}

	@Test
	void observationalLearningUnlocksBranchAtLevel1AndPersistsRoundTrip() {
		BranchProgressionMemory mem = new BranchProgressionMemory();
		var cfg = SoulMateConfig.ProgressionAndCoopConfig.DEFAULTS;

		assertFalse(mem.isUnlocked(LifeBranchDefinition.LUMBERJACK));
		Optional<LearningMoment> moment = Optional.empty();
		for (int i = 0; i < 7; i++) {
			moment = mem.recordObservation(new ObservationEvent(
					LifeBranchDefinition.LUMBERJACK, "chop_log", 6.0f, new BlockPos3i(i, 64, 0), 100L + i * 10L, false), cfg);
		}
		assertTrue(moment.isPresent(), "7x6=42 XP should unlock lumberjack Lv. 1 (baseXp=40)");
		assertEquals(1, moment.get().newLevel());
		assertTrue(moment.get().viaObservation());
		assertTrue(mem.isUnlocked(LifeBranchDefinition.LUMBERJACK));

		String encoded = BranchProgressionMemory.encode(mem);
		BranchProgressionMemory decoded = BranchProgressionMemory.decode(encoded);
		assertEquals(1, decoded.rawLevel(LifeBranchDefinition.LUMBERJACK));
		assertTrue(decoded.isUnlocked(LifeBranchDefinition.LUMBERJACK));
	}

	@Test
	void ownerEngagementTrackerDetectsSlidingWindowBurstsAndProactiveCoopGatesOnUnlockAndEmotions() {
		MemoryStore store = new MemoryStore();
		BranchProgressionMemory prog = store.get(BranchProgressionMemory.TYPE);
		EmotionPersonalityMemory emo = store.get(EmotionPersonalityMemory.TYPE);

		// Record 4 lumberjack actions within 30s window
		for (int i = 0; i < 4; i++) {
			prog.engagementTracker().recordOwnerAction(LifeBranchDefinition.LUMBERJACK, new BlockPos3i(10 + i, 64, 5), 1000L + i * 20L);
		}
		Optional<OwnerEngagementTracker.EngagementSignal> sig = prog.engagementTracker().activeEngagement(1100L, 1.0);
		assertTrue(sig.isPresent());
		assertEquals(LifeBranchDefinition.LUMBERJACK, sig.get().branchId());

		// Build test BtContext
		BtContext ctx = testContext(store, CompanionStance.FOLLOW, 1100L);
		WorldSituation calmNearOwner = new WorldSituation(
				true, 25.0, 1.0f, OwnerActivity.IDLE, false, false, 15, false, false, Double.MAX_VALUE, 1100L);
		ProactiveCoopImpulse impulse = new ProactiveCoopImpulse();

		// Locked at Lv. 0 -> NONE
		assertEquals(ImpulseScore.NONE, impulse.evaluate(ctx, calmNearOwner, MindState.DEFAULT, MindControl.NOOP.memory()));

		// Unlock Lv. 1 -> scores positively!
		prog.recordObservation(new ObservationEvent(
				LifeBranchDefinition.LUMBERJACK, "chop_log", 45.0f, new BlockPos3i(10, 64, 5), 1050L, false));
		ImpulseScore active = impulse.evaluate(ctx, calmNearOwner, MindState.DEFAULT, MindControl.NOOP.memory());
		assertTrue(active.score() >= 0.55);

		// High OFFENDED emotion -> suppresses proactive co-op!
		emo.applyDelta(EmotionType.OFFENDED, 0.80f, "test_offended");
		assertEquals(ImpulseScore.NONE, impulse.evaluate(ctx, calmNearOwner, MindState.DEFAULT, MindControl.NOOP.memory()));

		// After window expires (> 600t), engagement clears
		assertTrue(prog.engagementTracker().activeEngagement(1800L, 1.0).isEmpty());
	}

	@Test
	void homeAttachmentTwoCheckHysteresisAndRelocationArchiveAndComfortImpulse() {
		HomeAttachmentMemory homeMem = new HomeAttachmentMemory();
		BlockPos3i baseA = new BlockPos3i(100, 64, 100);
		HomeEvidence evA = HomeEvidenceEvaluator.scoreCounts(baseA, true, 4, true, 1, 2, 2, 3);
		assertTrue(evA.totalScore() >= HomeEvidenceEvaluator.CONFIRM_SCORE_THRESHOLD);

		// 1st check -> CHECKING_1_OF_2 (not yet confirmed!)
		var out1 = homeMem.applyEvidence(evA);
		assertFalse(out1.newlyConfirmed());
		assertEquals(HomeConfirmationState.CHECKING_1_OF_2, homeMem.snapshot().state());
		assertTrue(homeMem.activeHome().isEmpty());

		// 2nd consecutive check -> CONFIRMED!
		var out2 = homeMem.applyEvidence(evA);
		assertTrue(out2.newlyConfirmed());
		assertEquals(HomeConfirmationState.CONFIRMED, homeMem.snapshot().state());
		assertEquals(Optional.of(baseA), homeMem.activeHome());

		// Distant candidate (> 48 blocks) with 2 nights slept + 2 checks -> relocates & archives old home
		BlockPos3i baseB = new BlockPos3i(220, 64, 100);
		homeMem.recordNightSleptNear(baseB);
		homeMem.recordNightSleptNear(baseB);
		HomeEvidence evB = HomeEvidenceEvaluator.scoreCounts(baseB, true, 4, true, 2, 2, 1, 2);
		assertFalse(homeMem.applyEvidence(evB).relocated());
		var reloc = homeMem.applyEvidence(evB);
		assertTrue(reloc.relocated());
		assertEquals(Optional.of(baseA), reloc.archivedOldHome());
		assertEquals(Optional.of(baseB), homeMem.activeHome());

		// Persistence round-trip
		String encoded = HomeAttachmentMemory.encode(homeMem);
		HomeAttachmentMemory decoded = HomeAttachmentMemory.decode(encoded);
		assertEquals(Optional.of(baseB), decoded.activeHome());
		assertEquals(HomeConfirmationState.CONFIRMED, decoded.snapshot().state());

		// HomeComfortImpulse activates during rain near confirmed home
		MemoryStore store = new MemoryStore();
		store.get(HomeAttachmentMemory.TYPE).applyEvidence(evA);
		store.get(HomeAttachmentMemory.TYPE).applyEvidence(evA);
		BtContext ctx = testContext(store, CompanionStance.ASSIST, 2000L, baseA);
		WorldSituation rainy = new WorldSituation(
				true, 16.0, 1.0f, OwnerActivity.IDLE, true, false, 10, false, false, Double.MAX_VALUE, 2000L);
		HomeComfortImpulse comfort = new HomeComfortImpulse();
		assertTrue(comfort.evaluate(ctx, rainy, MindState.DEFAULT, MindControl.NOOP.memory()).score() >= 0.45);

		// UI section JSON encodes both branches and home
		String uiJson = ProgressionAndHomeService.encodeUiSectionJson(
				store.get(BranchProgressionMemory.TYPE), store.get(HomeAttachmentMemory.TYPE).snapshot(), 2000L);
		assertTrue(uiJson.contains("\"branches\""));
		assertTrue(uiJson.contains("\"confirmed\""));

		// Reset clears home
		homeMem.resetHome();
		assertTrue(homeMem.activeHome().isEmpty());
		assertEquals(HomeConfirmationState.SEARCHING, homeMem.snapshot().state());
	}

	private static BtContext testContext(MemoryStore store, CompanionStance stance, long gameTime) {
		return testContext(store, stance, gameTime, new BlockPos3i(0, 64, 0));
	}

	private static BtContext testContext(MemoryStore store, CompanionStance stance, long gameTime, BlockPos3i pos) {
		MindControl mind = new MindControl() {
			@Override public WorldSituation situation() { return WorldSituation.EMPTY; }
			@Override public void updateSituation(WorldSituation situation) { }
			@Override public MindState state() { return MindState.DEFAULT; }
			@Override public void adjustMood(float delta) { }
			@Override public void adjustTrust(float delta) { }
			@Override public void adjustEnergy(float delta) { }
			@Override public com.soulmate.api.mind.EpisodicMemoryView memory() { return MindControl.NOOP.memory(); }
			@Override public MemoryStoreView memories() { return store; }
			@Override public CompanionStance stance() { return stance; }
		};
		BaseStubCompanionView stub = new BaseStubCompanionView() {
			@Override public double x() { return pos.x() + 0.5; }
			@Override public double y() { return pos.y(); }
			@Override public double z() { return pos.z() + 0.5; }
			@Override public int blockX() { return pos.x(); }
			@Override public int blockY() { return pos.y(); }
			@Override public int blockZ() { return pos.z(); }
			@Override public MindControl mind() { return mind; }
		};
		Blackboard bb = new Blackboard();
		return new BtContext() {
			@Override public com.soulmate.api.CompanionView companion() { return stub; }
			@Override public BtBlackboard blackboard() { return bb; }
			@Override public long gameTime() { return gameTime; }
			@Override public long deltaTicks() { return 1L; }
		};
	}
}
