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
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.BtBlackboard;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.MemoryKey;
import com.soulmate.registry.BehaviorBranchRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BehaviorTreeEngineTest {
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
			@Override
			public BtStatus tick(BtContext ctx) {
				return BtStatus.RUNNING;
			}

			@Override
			public void onStop(BtContext ctx) {
				lowStopped.incrementAndGet();
			}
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
			@Override
			public BtStatus tick(BtContext ctx) {
				return BtStatus.RUNNING;
			}

			@Override
			public void onStop(BtContext ctx) {
				timeoutStops.incrementAndGet();
			}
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
				c -> {
					steps.incrementAndGet();
					return BtStatus.SUCCESS;
				},
				c -> {
					steps.incrementAndGet();
					return BtStatus.SUCCESS;
				}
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
		view.ownerX = 10.0; // 10 blocks away -> should follow

		runner.tick(view, 0L);
		assertEquals(SoulMateMod.id("follow_owner"), runner.debugger().activeBranchId());
		assertTrue(view.navigating);
		assertEquals(4, runner.debugger().currentLodInterval());
		assertTrue(runner.blackboard().has(CompanionMemoryKeys.OWNER_DISTANCE_SQ, 0L));

		// Throttled tick at gameTime=2 should be skipped
		runner.tick(view, 2L);
		assertEquals(0L, runner.debugger().lastTickGameTime());

		// Owner walks close (2 blocks away) -> switches to idle and stops navigation
		view.ownerX = 2.0;
		runner.tick(view, 4L);
		assertEquals(SoulMateMod.id("idle_look_around"), runner.debugger().activeBranchId());
		assertFalse(view.navigating);
		assertTrue(view.lookedAtCount > 0);
		assertEquals(4L, runner.debugger().lastDeltaTicks());

		// Owner teleports far away (50 blocks) -> FollowOwner triggers teleport & LOD widens to 12
		view.ownerX = 50.0;
		runner.tick(view, 8L);
		assertTrue(view.teleported);
		assertEquals(12, runner.debugger().currentLodInterval());
	}

	private record TestCtx(CompanionView companion, BtBlackboard blackboard, long gameTime, long deltaTicks)
			implements BtContext {
	}

	private static final class FakeCompanionView implements CompanionView {
		final UUID companionUuid = UUID.randomUUID();
		final UUID ownerUuid = UUID.randomUUID();
		double x = 0.0, y = 64.0, z = 0.0;
		double ownerX = 0.0, ownerY = 64.0, ownerZ = 0.0;
		boolean ownerOnline = true;
		boolean sameDim = true;
		boolean navigating = false;
		boolean teleported = false;
		int lookedAtCount = 0;

		@Override public UUID companionUuid() { return companionUuid; }
		@Override public UUID ownerUuid() { return ownerUuid; }
		@Override public int generationId() { return 1; }
		@Override public double x() { return x; }
		@Override public double y() { return y; }
		@Override public double z() { return z; }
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
		@Override public void stopNavigation() { navigating = false; }
		@Override public boolean isNavigating() { return navigating; }
		@Override public void lookAt(double tx, double ty, double tz) { lookedAtCount++; }
		@Override public boolean teleportNearOwner() { teleported = true; return true; }
	}
}
