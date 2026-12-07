package com.soulmate.ai.mind;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.engine.Blackboard;
import com.soulmate.ai.bt.leaf.CollectDropsNode;
import com.soulmate.ai.bt.leaf.ReturnToOwnerNode;
import com.soulmate.ai.mind.impulse.CareForOwnerImpulse;
import com.soulmate.ai.mind.impulse.CuriosityImpulse;
import com.soulmate.ai.mind.impulse.ProtectOwnerImpulse;
import com.soulmate.ai.mind.impulse.ShelterImpulse;
import com.soulmate.ai.mind.impulse.SocialGreetingImpulse;
import com.soulmate.ai.sensor.SituationSensor;
import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtBlackboard;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.view.MindControl;
import com.soulmate.core.brain.BodyLanguageController;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CognitiveBrainTest {
	@Test
	void mindStateClampsBoundsAndAppliesDeltas() {
		MindState state = MindState.DEFAULT
				.withMoodDelta(5.0f)
				.withTrustDelta(200.0f)
				.withEnergyDelta(-5.0f);
		assertEquals(1.0f, state.mood(), 1e-5f);
		assertEquals(100.0f, state.trust(), 1e-5f);
		assertEquals(0.0f, state.energy(), 1e-5f);

		MindState low = state.withMoodDelta(-3.0f).withTrustDelta(-150.0f).withEnergyDelta(2.0f);
		assertEquals(-1.0f, low.mood(), 1e-5f);
		assertEquals(0.0f, low.trust(), 1e-5f);
		assertEquals(1.0f, low.energy(), 1e-5f);
	}

	@Test
	void episodicMemoryBoundsCapacityAndDeduplicatesBackToBackEvents() {
		EpisodicMemory memory = new EpisodicMemory(3);
		memory.record(MemoryEvent.of(MemoryEventType.WEATHER_CHANGED, "rain_started", 100L, 4));
		// Duplicate within 40 ticks replaces timestamp without consuming a second slot
		memory.record(MemoryEvent.of(MemoryEventType.WEATHER_CHANGED, "rain_started", 120L, 5));
		assertEquals(1, memory.size());
		assertEquals(120L, memory.latestOfType(MemoryEventType.WEATHER_CHANGED).orElseThrow().gameTime());

		memory.record(MemoryEvent.of(MemoryEventType.NIGHT_FELL, "night_started", 200L, 4));
		memory.record(MemoryEvent.of(MemoryEventType.OWNER_HURT, "owner_took_damage", 250L, 7));
		memory.record(MemoryEvent.of(MemoryEventType.TASK_COMPLETED, "chop_wood", 300L, 5));

		assertEquals(3, memory.size());
		assertTrue(memory.latestOfType(MemoryEventType.WEATHER_CHANGED).isEmpty());
		assertTrue(memory.hasRecent(MemoryEventType.TASK_COMPLETED, 20L, 310L));
		assertFalse(memory.hasRecent(MemoryEventType.TASK_COMPLETED, 5L, 310L));
	}

	@Test
	void utilityDirectorAppliesHysteresisCommitWindowUrgentPreemptionAndCooldowns() {
		AtomicInteger aStopped = new AtomicInteger(0);
		AtomicBoolean bUrgent = new AtomicBoolean(false);
		AtomicBoolean aCompletes = new AtomicBoolean(false);

		UtilityImpulse impulseA = new UtilityImpulse() {
			@Override public Identifier id() { return SoulMateMod.id("impulse_a"); }
			@Override public ImpulseScore evaluate(BtContext ctx, WorldSituation s, MindState m, EpisodicMemoryView mem) {
				return ImpulseScore.of(0.50, 30, 50, "steady");
			}
			@Override public BtNode createNode(BtContext ctx) {
				return new BtNode() {
					@Override public BtStatus tick(BtContext c) {
						return aCompletes.get() ? BtStatus.SUCCESS : BtStatus.RUNNING;
					}
					@Override public void onStop(BtContext c) { aStopped.incrementAndGet(); }
				};
			}
		};

		UtilityImpulse impulseB = new UtilityImpulse() {
			@Override public Identifier id() { return SoulMateMod.id("impulse_b"); }
			@Override public ImpulseScore evaluate(BtContext ctx, WorldSituation s, MindState m, EpisodicMemoryView mem) {
				return bUrgent.get()
						? ImpulseScore.of(0.92, 10, 0, "urgent_override")
						: ImpulseScore.of(0.58, 10, 0, "slightly_higher");
			}
			@Override public BtNode createNode(BtContext ctx) {
				return c -> BtStatus.RUNNING;
			}
		};

		UtilityDirector director = new UtilityDirector(List.of(impulseA, impulseB));
		StubCompanionView view = new StubCompanionView();
		Blackboard bb = new Blackboard();
		EpisodicMemory mem = new EpisodicMemory();

		// Start with B (0.58 > 0.50)
		assertEquals(BtStatus.RUNNING, director.tick(new TestCtx(view, bb, 0L, 4L), WorldSituation.EMPTY, MindState.DEFAULT, mem));
		assertEquals(impulseB.id(), director.activeImpulseId());

		// Switch cleanly to single-impulse director to test hysteresis + commit + urgent preemption + cooldown
		UtilityDirector controlled = new UtilityDirector(List.of(impulseA, new UtilityImpulse() {
			@Override public Identifier id() { return SoulMateMod.id("impulse_b2"); }
			@Override public ImpulseScore evaluate(BtContext ctx, WorldSituation s, MindState m, EpisodicMemoryView memory) {
				if (ctx.gameTime() == 0L) {
					return ImpulseScore.NONE;
				}
				return bUrgent.get()
						? ImpulseScore.of(0.92, 10, 0, "urgent")
						: ImpulseScore.of(0.60, 10, 0, "mild_higher");
			}
			@Override public BtNode createNode(BtContext ctx) { return c -> BtStatus.RUNNING; }
		}));

		// Tick 0: A starts (0.50, commit 30t, cooldown 50t)
		controlled.tick(new TestCtx(view, bb, 0L, 4L), WorldSituation.EMPTY, MindState.DEFAULT, mem);
		assertEquals(impulseA.id(), controlled.activeImpulseId());

		// Tick 10: B2 scores 0.60, but A has hysteresis (0.50 + 0.15 = 0.65) and commit window -> A stays active
		controlled.tick(new TestCtx(view, bb, 10L, 4L), WorldSituation.EMPTY, MindState.DEFAULT, mem);
		assertEquals(impulseA.id(), controlled.activeImpulseId());
		assertEquals(0, aStopped.get());

		// Tick 16: B2 becomes urgent (0.92 >= 0.85 and +0.42 over A) -> preempts A even inside commit window!
		bUrgent.set(true);
		controlled.tick(new TestCtx(view, bb, 16L, 4L), WorldSituation.EMPTY, MindState.DEFAULT, mem);
		assertEquals(SoulMateMod.id("impulse_b2"), controlled.activeImpulseId());
		assertEquals(1, aStopped.get());

		// Tick 30: even if B2 drops out, A is on cooldown until 16 + 50 = 66
		bUrgent.set(false);
		assertTrue(controlled.debugSummary().contains("impulse_b2"));

		// Verify cooldown expires cleanly after completion on a fresh director
		UtilityDirector cooldownDir = new UtilityDirector(List.of(impulseA));
		aCompletes.set(true);
		assertEquals(BtStatus.SUCCESS, cooldownDir.tick(new TestCtx(view, bb, 100L, 4L), WorldSituation.EMPTY, MindState.DEFAULT, mem));
		// On cooldown until 150 -> returns FAILURE at 120, then eligible again at 150
		assertEquals(BtStatus.FAILURE, cooldownDir.tick(new TestCtx(view, bb, 120L, 4L), WorldSituation.EMPTY, MindState.DEFAULT, mem));
		assertEquals(BtStatus.SUCCESS, cooldownDir.tick(new TestCtx(view, bb, 150L, 4L), WorldSituation.EMPTY, MindState.DEFAULT, mem));
	}

	@Test
	void protectOwnerImpulseEnforcesStrictDefensivePerimeterAndRecordsMemory() {
		ProtectOwnerImpulse impulse = new ProtectOwnerImpulse();
		StubCompanionView view = new StubCompanionView();
		Blackboard bb = new Blackboard();
		TestCtx ctx = new TestCtx(view, bb, 50L, 4L);

		// No hostile -> inactive
		assertFalse(impulse.evaluate(ctx, WorldSituation.EMPTY, MindState.DEFAULT, view.mind().memory()).isEligible());

		// Hostile near owner, but owner too far (> 18 blocks) -> do not run off
		WorldSituation tooFar = new WorldSituation(
				true, 25.0 * 25.0, 0.8f, OwnerActivity.MOVING, false, false, 15, false, true, 9.0, 50L);
		assertFalse(impulse.evaluate(ctx, tooFar, MindState.DEFAULT, view.mind().memory()).isEligible());

		// Hostile within defensive perimeter and companion nearby -> high urgency score
		WorldSituation threat = new WorldSituation(
				true, 4.0 * 4.0, 0.45f, OwnerActivity.LOW_HEALTH, false, false, 15, false, true, 9.0, 50L);
		ImpulseScore score = impulse.evaluate(ctx, threat, MindState.DEFAULT, view.mind().memory());
		assertTrue(score.score() >= 0.90);

		// Executing node engages hostile, boosts trust, and records PROTECTED_OWNER in memory
		view.hostileEngaged = true;
		BtNode node = impulse.createNode(ctx);
		assertEquals(BtStatus.RUNNING, node.tick(ctx));
		assertTrue(view.mind().state().trust() > MindState.DEFAULT.trust());
		assertTrue(view.mind().memory().latestOfType(MemoryEventType.PROTECTED_OWNER).isPresent());
	}

	@Test
	void situationSensorRecordsWeatherNightAndOwnerDamageTransitions() {
		SituationSensor sensor = new SituationSensor();
		StubCompanionView view = new StubCompanionView();
		Blackboard bb = new Blackboard();

		view.sampledSituation = new WorldSituation(
				true, 9.0, 1.0f, OwnerActivity.IDLE, false, false, 15, false, false, Double.MAX_VALUE, 10L);
		sensor.sense(new TestCtx(view, bb, 10L, 4L));
		assertEquals(0, view.mind().memory().size());

		view.sampledSituation = new WorldSituation(
				true, 9.0, 0.7f, OwnerActivity.IDLE, true, true, 4, false, false, Double.MAX_VALUE, 20L);
		sensor.sense(new TestCtx(view, bb, 20L, 4L));
		assertTrue(view.mind().memory().latestOfType(MemoryEventType.WEATHER_CHANGED).isPresent());
		assertTrue(view.mind().memory().latestOfType(MemoryEventType.NIGHT_FELL).isPresent());
		assertTrue(view.mind().memory().latestOfType(MemoryEventType.OWNER_HURT).isPresent());
	}

	@Test
	void domainSubViewsDelegateCleanlyWithoutBreakingLegacyApi() {
		StubCompanionView view = new StubCompanionView();
		view.social().notifyOwnerLocalized("message.soulmate.order_cancelled");
		assertEquals("message.soulmate.order_cancelled", view.lastNotification);
		assertEquals(20.0f, view.body().maxHealth(), 1e-5f);
		assertFalse(view.motor().isNavigating());
		assertEquals(0, view.bag().itemCount());
		assertTrue(view.orders().activeTask().isEmpty());
	}

	@Test
	void collectDropsNodeSkipsStalledOrArrivedUnreachableDropPromptlyInsteadOfFreezing() {
		StubCompanionView view = new StubCompanionView();
		BlockPos3i stuckDrop = new BlockPos3i(3, 64, 0);
		view.fakeDrop = stuckDrop;
		view.fakeStepStatus = PathStepStatus.ARRIVED;

		CollectDropsNode node = new CollectDropsNode(8.5, "#minecraft:logs", 1.15, 110L);
		Blackboard bb = new Blackboard();

		BtStatus status = BtStatus.RUNNING;
		int ticks = 0;
		for (long t = 0; t < 30; t += 2) {
			ticks += 2;
			status = node.tick(new TestCtx(view, bb, t, 2L));
			if (status == BtStatus.SUCCESS) {
				break;
			}
		}
		assertEquals(BtStatus.SUCCESS, status, "Should finish promptly instead of stalling 110 ticks");
		assertTrue(ticks <= 14, "Expected prompt skip within ~10 ticks, took " + ticks);
	}

	@Test
	void returnToOwnerNodeCompletesImmediatelyAtComfortableTossRangeInsteadOfDeadlocking() {
		StubCompanionView view = new StubCompanionView();
		view.fakeOwnerDistSq = 2.6 * 2.6; // previously deadlocked between A* 2.5 stop and ReturnToOwner 2.4!
		ReturnToOwnerNode node = new ReturnToOwnerNode(2.4, 1.15, 180L);
		Blackboard bb = new Blackboard();
		assertEquals(BtStatus.SUCCESS, node.tick(new TestCtx(view, bb, 0L, 2L)));
	}

	@Test
	void crouchGreetingDetectorRecognizesDoubleShiftTapAndConsumesCleanly() {
		BodyLanguageController.CrouchGreetingDetector detector = new BodyLanguageController.CrouchGreetingDetector();
		// Single crouch press does NOT trigger greeting
		detector.sample(true, true, 10L);
		detector.sample(true, false, 14L);
		assertFalse(detector.hasPendingGreeting(15L));

		// Second press within 40 ticks triggers pending greeting
		detector.sample(true, true, 22L);
		assertTrue(detector.hasPendingGreeting(22L));
		assertTrue(detector.hasPendingGreeting(50L));
		assertFalse(detector.hasPendingGreeting(65L));

		// Consume clears immediately
		detector.sample(true, false, 70L);
		detector.sample(true, true, 75L);
		detector.sample(true, false, 78L);
		detector.sample(true, true, 85L);
		assertTrue(detector.hasPendingGreeting(86L));
		detector.consume();
		assertFalse(detector.hasPendingGreeting(86L));

		// WorldSituation convenience helpers work for hungry / POI / shelter
		WorldSituation rich = new WorldSituation(
				true, 9.0, 0.9f, true, true, OwnerActivity.CROUCHING,
				true, false, 4, false, false, Double.MAX_VALUE,
				Optional.of(new PointOfInterest(PointOfInterest.Kind.CAMPFIRE, new BlockPos3i(2, 64, 2))),
				Optional.of(new BlockPos3i(4, 64, 0)),
				100L);
		assertTrue(rich.ownerNeedsFood());
		assertTrue(rich.isDark());
		assertTrue(rich.nearbyPoi().isPresent());
		assertTrue(rich.nearbyShelter().isPresent());
	}

	@Test
	void phaseCLivingImpulsesEvaluateAndExecuteCleanly() {
		StubCompanionView view = new StubCompanionView();
		Blackboard bb = new Blackboard();
		TestCtx ctx = new TestCtx(view, bb, 100L, 4L);

		// 1. SocialGreetingImpulse responds to Shift-Shift greeting and records memory + trust
		SocialGreetingImpulse greeting = new SocialGreetingImpulse();
		WorldSituation greetSit = new WorldSituation(
				true, 9.0, 1.0f, false, true, OwnerActivity.CROUCHING,
				false, false, 15, false, false, Double.MAX_VALUE,
				Optional.empty(), Optional.empty(), 100L);
		view.mind().updateSituation(greetSit);
		assertTrue(greeting.evaluate(ctx, greetSit, MindState.DEFAULT, view.mind().memory()).score() >= 0.80);
		BtNode greetNode = greeting.createNode(ctx);
		assertEquals(BtStatus.RUNNING, greetNode.tick(ctx));
		assertTrue(view.mind().memory().latestOfType(MemoryEventType.GREETED_OWNER).isPresent());
		assertTrue(view.mind().state().trust() > MindState.DEFAULT.trust());

		// 2. CareForOwnerImpulse shares 1 food when owner is hurt and bag has food
		CareForOwnerImpulse care = new CareForOwnerImpulse();
		WorldSituation hurtOwner = new WorldSituation(
				true, 4.0, 0.4f, true, false, OwnerActivity.LOW_HEALTH,
				false, false, 15, false, false, Double.MAX_VALUE,
				Optional.empty(), Optional.empty(), 120L);
		assertFalse(care.evaluate(ctx, hurtOwner, MindState.DEFAULT, view.mind().memory()).isEligible());
		view.fakeEdibleCount = 3;
		assertTrue(care.evaluate(ctx, hurtOwner, MindState.DEFAULT, view.mind().memory()).score() >= 0.80);
		view.fakeOwnerDistSq = 4.0;
		BtNode careNode = care.createNode(ctx);
		assertEquals(BtStatus.SUCCESS, careNode.tick(new TestCtx(view, bb, 120L, 4L)));
		assertEquals("message.soulmate.care_food", view.lastNotification);
		assertTrue(view.mind().memory().latestOfType(MemoryEventType.CARED_FOR_OWNER).isPresent());

		// 3. ShelterImpulse activates when raining & exposed with nearby roof, and completes upon reaching shelter
		ShelterImpulse shelter = new ShelterImpulse();
		WorldSituation rainSit = new WorldSituation(
				true, 9.0, 1.0f, false, false, OwnerActivity.IDLE,
				true, false, 10, false, false, Double.MAX_VALUE,
				Optional.empty(), Optional.of(new BlockPos3i(0, 64, 0)), 140L);
		view.mind().updateSituation(rainSit);
		assertTrue(shelter.evaluate(ctx, rainSit, MindState.DEFAULT, view.mind().memory()).score() >= 0.55);
		BtNode shelterNode = shelter.createNode(ctx);
		assertEquals(BtStatus.SUCCESS, shelterNode.tick(new TestCtx(view, bb, 140L, 4L)));
		assertTrue(view.mind().memory().latestOfType(MemoryEventType.SHELTERED_FROM_RAIN).isPresent());

		// 4. CuriosityImpulse activates gently when calm near a POI, never during rain or combat
		CuriosityImpulse curiosity = new CuriosityImpulse();
		WorldSituation poiSit = new WorldSituation(
				true, 9.0, 1.0f, false, false, OwnerActivity.IDLE,
				false, false, 15, false, false, Double.MAX_VALUE,
				Optional.of(new PointOfInterest(PointOfInterest.Kind.CAMPFIRE, new BlockPos3i(1, 64, 0))),
				Optional.empty(), 160L);
		view.mind().updateSituation(poiSit);
		assertTrue(curiosity.evaluate(ctx, poiSit, MindState.DEFAULT, view.mind().memory()).score() >= 0.40);
		assertFalse(curiosity.evaluate(ctx, rainSit, MindState.DEFAULT, view.mind().memory()).isEligible());
		BtNode curNode = curiosity.createNode(ctx);
		assertEquals(BtStatus.RUNNING, curNode.tick(new TestCtx(view, bb, 160L, 4L)));
		assertEquals(BtStatus.SUCCESS, curNode.tick(new TestCtx(view, bb, 200L, 4L)));
	}

	private record TestCtx(CompanionView companion, BtBlackboard blackboard, long gameTime, long deltaTicks)
			implements BtContext {
	}

	private static final class StubCompanionView implements CompanionView {
		private final EpisodicMemory memory = new EpisodicMemory();
		private WorldSituation situation = WorldSituation.EMPTY;
		private MindState mindState = MindState.DEFAULT;
		WorldSituation sampledSituation = WorldSituation.EMPTY;
		boolean hostileEngaged = false;
		String lastNotification = "";
		BlockPos3i fakeDrop = null;
		PathStepStatus fakeStepStatus = PathStepStatus.MOVING;
		double fakeOwnerDistSq = 4.0;
		int fakeEdibleCount = 0;

		private final MindControl mindControl = new MindControl() {
			@Override public WorldSituation situation() { return situation; }
			@Override public void updateSituation(WorldSituation updated) { situation = updated; }
			@Override public MindState state() { return mindState; }
			@Override public void adjustMood(float delta) { mindState = mindState.withMoodDelta(delta); }
			@Override public void adjustTrust(float delta) { mindState = mindState.withTrustDelta(delta); }
			@Override public void adjustEnergy(float delta) { mindState = mindState.withEnergyDelta(delta); }
			@Override public EpisodicMemoryView memory() { return memory; }
		};

		@Override public MindControl mind() { return mindControl; }
		@Override public WorldSituation sampleWorldSituation() { return sampledSituation; }
		@Override public UUID companionUuid() { return UUID.nameUUIDFromBytes("c".getBytes()); }
		@Override public UUID ownerUuid() { return UUID.nameUUIDFromBytes("o".getBytes()); }
		@Override public int generationId() { return 1; }
		@Override public double x() { return 0; }
		@Override public double y() { return 64; }
		@Override public double eyeY() { return 65.6; }
		@Override public double z() { return 0; }
		@Override public int blockX() { return 0; }
		@Override public int blockY() { return 64; }
		@Override public int blockZ() { return 0; }
		@Override public float health() { return 20f; }
		@Override public float maxHealth() { return 20f; }
		@Override public boolean isInImmediateDanger() { return false; }
		@Override public boolean escapeDanger() { return false; }
		@Override public boolean tryEatFood() { return false; }
		@Override public boolean isOwnerOnline() { return true; }
		@Override public boolean isOwnerInSameDimension() { return true; }
		@Override public double ownerX() { return 2; }
		@Override public double ownerY() { return 64; }
		@Override public double ownerZ() { return 0; }
		@Override public double ownerEyeY() { return 65.6; }
		@Override public double distanceToOwnerSq() { return fakeOwnerDistSq; }
		@Override public boolean navigateToOwner(double speedModifier) { return true; }
		@Override public PathStepStatus stepAStarToBlock(int x, int y, int z, double reach, double speed,
				boolean los, boolean leaves, boolean modify) { return fakeStepStatus; }
		@Override public Optional<BlockPos3i> findNearestCollectibleDrop(
				double radius, String optionalItemSpec, java.util.Set<BlockPos3i> excluded) {
			return (fakeDrop != null && (excluded == null || !excluded.contains(fakeDrop)))
					? Optional.of(fakeDrop) : Optional.empty();
		}
		@Override public void stopNavigation() { }
		@Override public boolean isNavigating() { return false; }
		@Override public void lookAt(double x, double y, double z) { }
		@Override public void swingHand() { }
		@Override public boolean teleportNearOwner() { return true; }
		@Override public boolean equipBestToolFor(int x, int y, int z) { return false; }
		@Override public boolean canHarvestBlock(int x, int y, int z) { return false; }
		@Override public float destroyProgressPerTick(int x, int y, int z) { return 0.1f; }
		@Override public void showBreakStage(int x, int y, int z, int stage) { }
		@Override public boolean breakBlockWithDrops(int x, int y, int z) { return false; }
		@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return true; }
		@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean leaves) { return true; }
		@Override public Optional<BlockPos3i> stepScanNaturalLog(BudgetedScanCursor c, int b) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> findAdjacentNaturalLog(BlockPos3i o) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> stepScanTargetBlock(BudgetedScanCursor c, String s, int b) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> findAdjacentTargetBlock(BlockPos3i o, String s) { return Optional.empty(); }
		@Override public Optional<FoodTarget> findSafeFoodTarget(double radius) { return Optional.empty(); }
		@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return false; }
		@Override public boolean huntWildFoodTarget(int entityId) { return false; }
		@Override public int pickupNearbyItems(double radius) { return 0; }
		@Override public int offerCollectedItemsToOwner(int maxStacks) { return 0; }
		@Override public Map<String, Integer> snapshotInventoryCounts() { return Map.of(); }
		@Override public int offerGainedItemsToOwner(Map<String, Integer> b, String s) { return 0; }
		@Override public int inventoryItemCount() { return 0; }
		@Override public int edibleItemCount() { return fakeEdibleCount; }
		@Override public int countMatchingItems(String s) { return fakeEdibleCount; }
		@Override public int transferMatchingItemsToOwner(String s, int m) {
			int give = Math.min(fakeEdibleCount, m);
			fakeEdibleCount -= give;
			return give;
		}
		@Override public boolean assistOwnerAgainstHostiles(double radius) { return hostileEngaged; }
		@Override public Optional<TaskInstance> activeTask() { return Optional.empty(); }
		@Override public boolean enqueueOrder(Identifier id, Map<String, String> p) { return false; }
		@Override public void completeActiveTask(String s) { }
		@Override public void failActiveTask(String r) { }
		@Override public Optional<ActiveRequest> activeRequest() { return Optional.empty(); }
		@Override public void completeActiveRequest(String s) { }
		@Override public void failActiveRequest(String r) { }
		@Override public void notifyOwner(String message) { lastNotification = message; }
		@Override public void playVoice(VoiceEvent event) { }
	}
}
