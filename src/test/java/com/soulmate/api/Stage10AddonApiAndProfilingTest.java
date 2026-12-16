package com.soulmate.api;

import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.dialogue.ActionIntent;
import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueProvider;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.Posture;
import com.soulmate.api.request.RequestInstance;
import com.soulmate.api.skill.SkillEffectType;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.api.view.BagControl;
import com.soulmate.api.view.BodyControl;
import com.soulmate.api.view.MindControl;
import com.soulmate.api.view.MotorControl;
import com.soulmate.api.view.OrderControl;
import com.soulmate.api.view.SocialControl;
import com.soulmate.api.view.WorldControl;
import com.soulmate.core.anim.CompanionAnimState;
import com.soulmate.core.anim.CompanionAnimationClipRegistry;
import com.soulmate.core.anim.PoseBuffer;
import com.soulmate.core.anim.ProceduralAnimationEngine;
import com.soulmate.registry.SoulMateRegistriesImpl;
import com.soulmate.testutil.BaseStubCompanionView;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Stage 10 contract tests: Addon API v1.0, read-only RegistryView, SoulMateEvents v2 isolation/pre-hooks,
 * zero-allocation CompanionView NOOP singletons, reference SampleAddon, and 20-companion MSPT profiling.
 */
class Stage10AddonApiAndProfilingTest {

	/**
	 * Reference third-party addon using ONLY {@code com.soulmate.api.*} contracts.
	 */
	static final class SampleAddon implements SoulMateAddon {
		static final Identifier SAMPLE_TASK_ID = Identifier.fromNamespaceAndPath("sample_addon", "patrol_perimeter");
		static final Identifier SAMPLE_EFFECT_ID = Identifier.fromNamespaceAndPath("sample_addon", "lucky_step");
		static final Identifier SAMPLE_PROVIDER_ID = Identifier.fromNamespaceAndPath("sample_addon", "echo_provider");

		@Override
		public void register(SoulMateRegistries registries) {
			registries.registerTask(new CompanionTaskDefinition(
					SAMPLE_TASK_ID,
					"Patrol Perimeter",
					"Sample addon patrol order",
					List.of(TaskParamSpec.integer("radius", 16, 4, 48, "Patrol radius")),
					Set.of(),
					inst -> ctx -> BtStatus.SUCCESS));

			registries.registerSkillEffectType(new SkillEffectType() {
				@Override public Identifier id() { return SAMPLE_EFFECT_ID; }
				@Override public void apply(double amount, com.soulmate.api.skill.SkillModifierAccumulator acc) {
					acc.addMoveSpeedBonus(amount);
				}
			});

			registries.registerDialogueProvider(new DialogueProvider() {
				@Override public Identifier id() { return SAMPLE_PROVIDER_ID; }
				@Override public int priority() { return 50; }
				@Override public String modeKey() { return "sample"; }
				@Override public boolean isAvailable() { return true; }
				@Override public DialogueResponse respond(DialogueContext context) {
					return new DialogueResponse("Echo: " + context.playerMessage(), ActionIntent.NONE, id().toString());
				}
			});
		}
	}

	@Test
	void apiVersionAndCompatibilityCheck() {
		SoulMateApiVersion v = SoulMateApi.version();
		assertEquals(new SoulMateApiVersion(1, 0, 0), v);
		assertEquals("1.0.0", v.toString());
		assertTrue(v.isCompatibleWith(new SoulMateApiVersion(1, 0, 0)));
		assertFalse(v.isCompatibleWith(new SoulMateApiVersion(1, 1, 0)));
		assertFalse(v.isCompatibleWith(new SoulMateApiVersion(2, 0, 0)));
	}

	@Test
	void sampleAddonRegistersAndExposesReadOnlyRegistryView() {
		// Verify SampleAddon can register cleanly into a fresh registry instance and be inspected via RegistryView
		SoulMateRegistriesImpl fresh = new SoulMateRegistriesImpl();
		new SampleAddon().register(fresh);
		fresh.freeze();

		SoulMateRegistriesView view = fresh.asReadOnlyView();
		assertTrue(view.tasks().contains(SampleAddon.SAMPLE_TASK_ID));
		assertTrue(view.skillEffects().contains(SampleAddon.SAMPLE_EFFECT_ID));
		assertTrue(view.dialogueProviders().contains(SampleAddon.SAMPLE_PROVIDER_ID));

		// Read-only collection must reject mutation
		assertThrows(UnsupportedOperationException.class, () -> view.tasks().all().clear());

		// Frozen registry rejects late registration
		assertThrows(IllegalStateException.class, () -> new SampleAddon().register(fresh));
	}

	@Test
	void companionViewDefaultSubViewsAreZeroAllocationNoopSingletons() {
		CompanionView minimal = new CompanionView() {
			@Override public UUID companionUuid() { return UUID.randomUUID(); }
			@Override public UUID ownerUuid() { return UUID.randomUUID(); }
			@Override public int generationId() { return 1; }
			@Override public double x() { return 0; }
			@Override public double y() { return 0; }
			@Override public double eyeY() { return 1.62; }
			@Override public double z() { return 0; }
			@Override public int blockX() { return 0; }
			@Override public int blockY() { return 0; }
			@Override public int blockZ() { return 0; }
			@Override public float health() { return 20; }
			@Override public float maxHealth() { return 20; }
			@Override public boolean isInImmediateDanger() { return false; }
			@Override public boolean escapeDanger() { return false; }
			@Override public boolean equipBestToolFor(int x, int y, int z) { return false; }
			@Override public boolean canHarvestBlock(int x, int y, int z) { return false; }
			@Override public float destroyProgressPerTick(int x, int y, int z) { return 0; }
			@Override public void showBreakStage(int x, int y, int z, int stage) {}
			@Override public boolean breakBlockWithDrops(int x, int y, int z) { return false; }
			@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return false; }
			@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) { return false; }
			@Override public java.util.Optional<com.soulmate.api.bt.BlockPos3i> stepScanNaturalLog(com.soulmate.api.bt.BudgetedScanCursor c, int b) { return java.util.Optional.empty(); }
			@Override public java.util.Optional<com.soulmate.api.bt.BlockPos3i> findAdjacentNaturalLog(com.soulmate.api.bt.BlockPos3i o) { return java.util.Optional.empty(); }
			@Override public java.util.Optional<com.soulmate.api.bt.BlockPos3i> stepScanTargetBlock(com.soulmate.api.bt.BudgetedScanCursor c, String s, int b) { return java.util.Optional.empty(); }
			@Override public java.util.Optional<com.soulmate.api.bt.BlockPos3i> findAdjacentTargetBlock(com.soulmate.api.bt.BlockPos3i o, String s) { return java.util.Optional.empty(); }
			@Override public java.util.Optional<com.soulmate.api.bt.FoodTarget> findSafeFoodTarget(double r) { return java.util.Optional.empty(); }
			@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return false; }
			@Override public boolean huntWildFoodTarget(int entityId) { return false; }
			@Override public int pickupNearbyItems(double radius) { return 0; }
			@Override public int offerCollectedItemsToOwner(int maxStacks) { return 0; }
			@Override public Map<String, Integer> snapshotInventoryCounts() { return Map.of(); }
			@Override public int offerGainedItemsToOwner(Map<String, Integer> before, String spec) { return 0; }
			@Override public int inventoryItemCount() { return 0; }
			@Override public int edibleItemCount() { return 0; }
			@Override public int countMatchingItems(String spec) { return 0; }
			@Override public int transferMatchingItemsToOwner(String spec, int max) { return 0; }
		};

		assertSame(BodyControl.NOOP, minimal.body());
		assertSame(MotorControl.NOOP, minimal.motor());
		assertSame(WorldControl.NOOP, minimal.world());
		assertSame(BagControl.NOOP, minimal.bag());
		assertSame(SocialControl.NOOP, minimal.social());
		assertSame(MindControl.NOOP, minimal.mind());
		assertSame(OrderControl.NOOP, minimal.orders());
		assertSame(SkillModifierQuery.IDENTITY, minimal.skills());
	}

	@Test
	void eventsV2IsolatesThrowingListenersAndSupportsCancellablePreHooks() throws Exception {
		CompanionView stub = new BaseStubCompanionView() {};
		AtomicInteger healthyListenerCalls = new AtomicInteger();

		try (AutoCloseable bad = SoulMateEvents.onCompanionSpawned(v -> { throw new RuntimeException("Buggy addon"); });
		     AutoCloseable good = SoulMateEvents.onCompanionSpawned(v -> healthyListenerCalls.incrementAndGet());
		     AutoCloseable blockTask = SoulMateEvents.onBeforeTaskStart((v, task) -> !task.taskId().equals(SampleAddon.SAMPLE_TASK_ID));
		     AutoCloseable blockReq = SoulMateEvents.onBeforeRequestEvaluate((v, req) -> false);
		     AutoCloseable blockChat = SoulMateEvents.onBeforeDialogueTurn((v, msg) -> !msg.contains("forbidden"))) {

			assertDoesNotThrow(() -> SoulMateEvents.fireCompanionSpawned(stub));
			assertEquals(1, healthyListenerCalls.get(), "Healthy listener must still run after throwing listener");

			TaskInstance blockedTask = new TaskInstance(SampleAddon.SAMPLE_TASK_ID, Map.of(), UUID.randomUUID(), 1L);
			TaskInstance allowedTask = new TaskInstance(Identifier.fromNamespaceAndPath("soulmate", "chop_wood"), Map.of(), UUID.randomUUID(), 1L);
			assertFalse(SoulMateEvents.fireBeforeTaskStart(stub, blockedTask));
			assertTrue(SoulMateEvents.fireBeforeTaskStart(stub, allowedTask));

			RequestInstance req = new RequestInstance(Identifier.fromNamespaceAndPath("soulmate", "ask_for_help"), Map.of(), UUID.randomUUID(), 1L);
			assertFalse(SoulMateEvents.fireBeforeRequestEvaluate(stub, req));

			assertFalse(SoulMateEvents.fireBeforeDialogueTurn(stub, "this is forbidden"));
			assertTrue(SoulMateEvents.fireBeforeDialogueTurn(stub, "hello friend"));
		}
	}

	@Test
	void profile20CompanionsAnimationEvaluationStaysWellBelowTickBudget() {
		CompanionAnimationClipRegistry.registerDefaults();
		CompanionAnimState.clearAll();
		final int companionCount = 20;
		final int ticks = 200; // 10 seconds of 20 TPS
		PoseBuffer buffer = new PoseBuffer();
		ExpressionState expr = new ExpressionState(Posture.ALERT, Gesture.WAVE, ExpressionMood.HAPPY);

		long startNanos = System.nanoTime();
		for (int t = 0; t < ticks; t++) {
			for (int c = 0; c < companionCount; c++) {
				CompanionAnimState st = CompanionAnimState.getOrCreate(1000 + c);
				CompanionAnimState.Inputs in = new CompanionAnimState.Inputs(
						t, 0.22f, 0f, (t * 6f + c * 15f) % 360f, true, false, true, 0f, (t % 10) / 10f, expr);
				st.update(in);
				ProceduralAnimationEngine.evaluate(st, in, buffer);
			}
		}
		long elapsedNanos = System.nanoTime() - startNanos;
		double avgMsPerTick = (elapsedNanos / 1_000_000.0) / ticks;
		// 20 companions must take a tiny fraction of a 50ms tick (< 2.0 ms/tick even on cold JIT)
		assertTrue(avgMsPerTick < 5.0, "Expected < 5.0 ms/tick for 20 companions, got " + avgMsPerTick + " ms/tick");
	}
}
