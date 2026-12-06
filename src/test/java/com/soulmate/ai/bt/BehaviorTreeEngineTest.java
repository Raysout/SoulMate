package com.soulmate.ai.bt;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.ParallelNode;
import com.soulmate.ai.bt.composite.PrioritySelectorNode;
import com.soulmate.ai.bt.composite.SelectorNode;
import com.soulmate.ai.bt.composite.SequenceNode;
import com.soulmate.ai.bt.decorator.CooldownNode;
import com.soulmate.ai.bt.decorator.TimeoutNode;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.bt.engine.Blackboard;
import com.soulmate.ai.bt.leaf.FollowOwnerNode;
import com.soulmate.ai.bt.leaf.IdleLookAroundNode;
import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.ai.sensor.OwnerSensor;
import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtBlackboard;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.bt.MemoryKey;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.registry.BehaviorBranchRegistry;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BehaviorTreeEngineTest {
	@Test
	void blackboardRespectsTypeSafetyAndTtl() {
		Blackboard bb = new Blackboard();
		MemoryKey<Integer> key = MemoryKey.of(SoulMateMod.id("test_count"), Integer.class);

		bb.set(key, 42, 100L);
		assertEquals(42, bb.get(key, 99L).orElseThrow());
		assertTrue(bb.has(key, 99L));

		assertTrue(bb.get(key, 100L).isEmpty());
		assertFalse(bb.has(key, 100L));
		assertTrue(bb.snapshot(100L).isEmpty());
	}

	@Test
	void prioritySelectorInterruptsLowerBranchWithOnStop() {
		AtomicBoolean highActive = new AtomicBoolean(false);
		AtomicInteger lowStopped = new AtomicInteger(0);

		BtNode highNode = ctx -> highActive.get() ? BtStatus.RUNNING : BtStatus.FAILURE;
		BtNode lowNode = new BtNode() {
			@Override public BtStatus tick(BtContext ctx) { return BtStatus.RUNNING; }
			@Override public void onStop(BtContext ctx) { lowStopped.incrementAndGet(); }
		};

		PrioritySelectorNode selector = new PrioritySelectorNode(List.of(
				new PrioritySelectorNode.Entry(SoulMateMod.id("high"), 100, highNode),
				new PrioritySelectorNode.Entry(SoulMateMod.id("low"), 500, lowNode)
		));

		FakeCompanionView view = new FakeCompanionView();
		Blackboard bb = new Blackboard();

		assertEquals(BtStatus.RUNNING, selector.tick(new TestCtx(view, bb, 10L, 4L)));
		assertEquals(SoulMateMod.id("low"), selector.lastActiveId());
		assertEquals(0, lowStopped.get());

		highActive.set(true);
		assertEquals(BtStatus.RUNNING, selector.tick(new TestCtx(view, bb, 14L, 4L)));
		assertEquals(SoulMateMod.id("high"), selector.lastActiveId());
		assertEquals(1, lowStopped.get(), "Interrupted lower-priority branch must receive onStop()");
	}

	@Test
	void cooldownAndTimeoutUseGameTimeUnderThrottling() {
		AtomicInteger runs = new AtomicInteger(0);
		CooldownNode cooldown = new CooldownNode(ctx -> {
			runs.incrementAndGet();
			return BtStatus.SUCCESS;
		}, 20L);

		FakeCompanionView view = new FakeCompanionView();
		Blackboard bb = new Blackboard();

		assertEquals(BtStatus.SUCCESS, cooldown.tick(new TestCtx(view, bb, 100L, 4L)));
		assertEquals(BtStatus.FAILURE, cooldown.tick(new TestCtx(view, bb, 116L, 16L)));
		assertEquals(BtStatus.SUCCESS, cooldown.tick(new TestCtx(view, bb, 120L, 4L)));
		assertEquals(2, runs.get());

		AtomicInteger timeoutStops = new AtomicInteger(0);
		TimeoutNode timeout = new TimeoutNode(new BtNode() {
			@Override public BtStatus tick(BtContext ctx) { return BtStatus.RUNNING; }
			@Override public void onStop(BtContext ctx) { timeoutStops.incrementAndGet(); }
		}, 10L);

		assertEquals(BtStatus.RUNNING, timeout.tick(new TestCtx(view, bb, 200L, 4L)));
		assertEquals(BtStatus.RUNNING, timeout.tick(new TestCtx(view, bb, 208L, 8L)));
		assertEquals(BtStatus.FAILURE, timeout.tick(new TestCtx(view, bb, 212L, 4L)));
		assertEquals(1, timeoutStops.get());
	}

	@Test
	void sequenceSelectorAndParallelWorkCleanly() {
		FakeCompanionView view = new FakeCompanionView();
		Blackboard bb = new Blackboard();
		TestCtx ctx = new TestCtx(view, bb, 1L, 1L);

		AtomicInteger steps = new AtomicInteger(0);
		SequenceNode seq = new SequenceNode(List.of(
				c -> { steps.incrementAndGet(); return BtStatus.SUCCESS; },
				c -> { steps.incrementAndGet(); return BtStatus.SUCCESS; }
		));
		assertEquals(BtStatus.SUCCESS, seq.tick(ctx));
		assertEquals(2, steps.get());

		SelectorNode sel = new SelectorNode(List.of(c -> BtStatus.FAILURE, c -> BtStatus.SUCCESS));
		assertEquals(BtStatus.SUCCESS, sel.tick(ctx));

		ParallelNode par = new ParallelNode(
				List.of(c -> BtStatus.SUCCESS, c -> BtStatus.RUNNING),
				ParallelNode.Policy.REQUIRE_ONE_SUCCESS);
		assertEquals(BtStatus.SUCCESS, par.tick(ctx));
	}

	@Test
	void branchRegistrySortsByPriorityAndRejectsDuplicates() {
		BehaviorBranchRegistry registry = new BehaviorBranchRegistry();
		registry.register(new BehaviorBranch(SoulMateMod.id("idle"), 500, IdleLookAroundNode::new));
		registry.register(new BehaviorBranch(SoulMateMod.id("follow"), 400, FollowOwnerNode::new));

		List<BehaviorBranch> ordered = registry.orderedBranches();
		assertEquals(SoulMateMod.id("follow"), ordered.get(0).id());
		assertEquals(SoulMateMod.id("idle"), ordered.get(1).id());

		assertThrows(IllegalArgumentException.class, () ->
				registry.register(new BehaviorBranch(SoulMateMod.id("follow"), 300, FollowOwnerNode::new)));
	}

	@Test
	void runnerDrivesFollowThenSwitchesToIdleAndThrottlesLod() {
		BehaviorBranchRegistry registry = new BehaviorBranchRegistry();
		registry.register(new BehaviorBranch(SoulMateMod.id("follow_owner"), 400, FollowOwnerNode::new));
		registry.register(new BehaviorBranch(SoulMateMod.id("idle_look_around"), 500, IdleLookAroundNode::new));

		BehaviorTreeRunner runner = new BehaviorTreeRunner(
				RootCompanionTreeFactory.create(registry),
				List.of(new OwnerSensor()));

		FakeCompanionView view = new FakeCompanionView();
		view.ownerX = 10.0;

		runner.tick(view, 0L);
		assertEquals(SoulMateMod.id("follow_owner"), runner.debugger().activeBranchId());
		assertEquals(4, runner.debugger().currentLodInterval());
		assertTrue(runner.blackboard().has(CompanionMemoryKeys.OWNER_DISTANCE_SQ, 0L));

		runner.tick(view, 2L);
		assertEquals(0L, runner.debugger().lastTickGameTime());

		// After the brief 5-tick natural reaction pause, companion smoothly starts navigating
		runner.tick(view, 8L);
		assertTrue(view.navigating);

		view.ownerX = 2.0;
		runner.tick(view, 12L);
		assertEquals(SoulMateMod.id("idle_look_around"), runner.debugger().activeBranchId());
		assertFalse(view.navigating);
		assertTrue(view.lookedAtCount > 0);
		assertEquals(4L, runner.debugger().lastDeltaTicks());

		view.ownerX = 50.0;
		runner.tick(view, 16L);
		assertTrue(view.teleported);
		assertEquals(12, runner.debugger().currentLodInterval());
	}

	public record TestCtx(CompanionView companion, BtBlackboard blackboard, long gameTime, long deltaTicks)
			implements BtContext {
	}

	public static class FakeCompanionView implements CompanionView {
		public final UUID companionUuid = UUID.randomUUID();
		public final UUID ownerUuid = UUID.randomUUID();
		public double x = 0.0, y = 64.0, z = 0.0;
		public double ownerX = 0.0, ownerY = 64.0, ownerZ = 0.0;
		public boolean ownerOnline = true;
		public boolean sameDim = true;
		public boolean navigating = false;
		public boolean teleported = false;
		public int lookedAtCount = 0;
		public int lastBreakStage = -99;
		public boolean blockBroken = false;
		public boolean lineOfSight = true;
		public TaskInstance activeTask = null;
		public ActiveRequest activeRequest = null;
		public int matchingItemCount = 0;
		public int transferredMatchingItems = 0;
		public boolean hostileAssisted = false;
		public Identifier lastEnqueuedTaskId = null;
		public Map<String, String> lastEnqueuedTaskParams = Map.of();
		public boolean enqueueAllowed = true;
		public String lastCompletedRequestMsg = null;
		public String lastFailedRequestMsg = null;

		@Override public UUID companionUuid() { return companionUuid; }
		@Override public UUID ownerUuid() { return ownerUuid; }
		@Override public int generationId() { return 1; }
		@Override public double x() { return x; }
		@Override public double y() { return y; }
		@Override public double eyeY() { return y + 1.62; }
		@Override public double z() { return z; }
		@Override public int blockX() { return (int) Math.floor(x); }
		@Override public int blockY() { return (int) Math.floor(y); }
		@Override public int blockZ() { return (int) Math.floor(z); }
		@Override public float health() { return 20.0f; }
		@Override public float maxHealth() { return 20.0f; }
		@Override public boolean isInImmediateDanger() { return false; }
		@Override public boolean escapeDanger() { return false; }
		@Override public boolean tryEatFood() { return false; }
		@Override public boolean isOwnerOnline() { return ownerOnline; }
		@Override public boolean isOwnerInSameDimension() { return sameDim; }
		@Override public double ownerX() { return ownerX; }
		@Override public double ownerY() { return ownerY; }
		@Override public double ownerZ() { return ownerZ; }
		@Override public double ownerEyeY() { return ownerY + 1.62; }

		@Override
		public double distanceToOwnerSq() {
			double dx = x - ownerX;
			double dy = y - ownerY;
			double dz = z - ownerZ;
			return dx * dx + dy * dy + dz * dz;
		}

		@Override public void navigateTo(double tx, double ty, double tz, double speed) { navigating = true; }
		@Override public boolean navigateToOwner(double speed) { navigating = true; return true; }

		@Override
		public PathStepStatus stepAStarToBlock(
				int bx, int by, int bz, double reach, double speed,
				boolean requireLos, boolean allowThroughLeaves, boolean allowModify) {
			return PathStepStatus.MOVING;
		}

		@Override public void stopNavigation() { navigating = false; }
		@Override public boolean isNavigating() { return navigating; }
		@Override public void lookAt(double tx, double ty, double tz) { lookedAtCount++; }
		@Override public void swingHand() {}
		@Override public boolean teleportNearOwner() { teleported = true; return true; }
		@Override public boolean equipBestToolFor(int bx, int by, int bz) { return false; }
		@Override public boolean canHarvestBlock(int bx, int by, int bz) { return true; }
		@Override public float destroyProgressPerTick(int bx, int by, int bz) { return 0.1f; }
		@Override public void showBreakStage(int bx, int by, int bz, int stage) { lastBreakStage = stage; }
		@Override public boolean breakBlockWithDrops(int bx, int by, int bz) { blockBroken = true; return true; }
		@Override public boolean isBlockAirOrReplaceable(int bx, int by, int bz) { return blockBroken; }
		@Override public boolean hasLineOfSightToBlock(int bx, int by, int bz, boolean allowThroughLeaves) { return lineOfSight; }
		@Override public Optional<BlockPos3i> stepScanNaturalLog(BudgetedScanCursor c, int b) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> findAdjacentNaturalLog(BlockPos3i origin) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> stepScanTargetBlock(BudgetedScanCursor c, String s, int b) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> findAdjacentTargetBlock(BlockPos3i origin, String s) { return Optional.empty(); }
		@Override public Optional<FoodTarget> findSafeFoodTarget(double r) { return Optional.empty(); }
		@Override public boolean harvestRipeCropAndReplant(int bx, int by, int bz) { return false; }
		@Override public boolean huntWildFoodTarget(int entityId) { return false; }
		@Override public int pickupNearbyItems(double radius) { return 0; }
		@Override public int offerCollectedItemsToOwner(int maxStacks) { return 0; }
		@Override public Map<String, Integer> snapshotInventoryCounts() { return Map.of(); }
		@Override public int offerGainedItemsToOwner(Map<String, Integer> beforeCounts, String optionalItemSpec) { return 0; }
		@Override public int inventoryItemCount() { return matchingItemCount; }
		@Override public int edibleItemCount() { return matchingItemCount; }
		@Override public int countMatchingItems(String spec) { return matchingItemCount; }

		@Override
		public int transferMatchingItemsToOwner(String spec, int maxCount) {
			int give = Math.min(matchingItemCount, maxCount);
			matchingItemCount -= give;
			transferredMatchingItems += give;
			return give;
		}

		@Override public boolean assistOwnerAgainstHostiles(double radius) { return hostileAssisted; }
		@Override public Optional<TaskInstance> activeTask() { return Optional.ofNullable(activeTask); }

		@Override
		public boolean enqueueOrder(Identifier taskId, Map<String, String> params) {
			if (!enqueueAllowed) {
				return false;
			}
			lastEnqueuedTaskId = taskId;
			lastEnqueuedTaskParams = params != null ? Map.copyOf(params) : Map.of();
			activeTask = new TaskInstance(taskId, lastEnqueuedTaskParams, ownerUuid, 0L);
			return true;
		}

		@Override public void completeActiveTask(String summary) { activeTask = null; }
		@Override public void failActiveTask(String reason) { activeTask = null; }
		@Override public Optional<ActiveRequest> activeRequest() { return Optional.ofNullable(activeRequest); }

		@Override
		public void completeActiveRequest(String summary) {
			activeRequest = null;
			lastCompletedRequestMsg = summary;
		}

		@Override
		public void failActiveRequest(String reason) {
			activeRequest = null;
			lastFailedRequestMsg = reason;
		}

		@Override public void notifyOwner(String message) {}
		@Override public void playVoice(VoiceEvent event) {}
	}
}
