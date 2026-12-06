package com.soulmate.feature;

import com.soulmate.ai.bt.BehaviorTreeEngineTest;
import com.soulmate.ai.bt.engine.Blackboard;
import com.soulmate.ai.bt.leaf.ActiveTaskBranchNode;
import com.soulmate.ai.bt.leaf.BreakBlockNode;
import com.soulmate.ai.bt.leaf.MoveToPosNode;
import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.core.component.TaskQueueComponent;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.registry.CompanionTaskRegistry;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Stage3OrdersTest {
	@Test
	void taskRegistryNormalizesParamsAndBuildsAiToolSchema() {
		CompanionTaskRegistry registry = new CompanionTaskRegistry();
		registry.register(ChopWoodTask.definition());
		registry.register(FindFoodTask.definition());
		registry.register(MineBlocksTask.definition());

		assertEquals(3, registry.size());
		assertThrows(IllegalArgumentException.class, () -> registry.register(ChopWoodTask.definition()));

		CompanionTaskDefinition mineDef = registry.get(MineBlocksTask.ID).orElseThrow();
		Map<String, String> normalized = mineDef.normalizeParams(Map.of("count", "999", "target", "  #minecraft:iron_ores  "));
		assertEquals("64", normalized.get("count"), "Count must be clamped to maxInt=64");
		assertEquals("#minecraft:iron_ores", normalized.get("target"));

		String schema = registry.buildAiToolSchemaSummary();
		assertTrue(schema.contains("soulmate:chop_wood"));
		assertTrue(schema.contains("soulmate:find_food"));
		assertTrue(schema.contains("soulmate:mine_blocks"));
	}

	@Test
	void budgetedScanCursorVisitsExactVolume() {
		BudgetedScanCursor cursor = new BudgetedScanCursor(10, 64, -5, 2, 1);
		int visited = 0;
		while (!cursor.isCompleted()) {
			visited++;
			cursor.advance();
		}
		// (2*2+1) * (2*1+1) * (2*2+1) = 5 * 3 * 5 = 75 cells
		assertEquals(75, visited);
		assertTrue(cursor.isCompleted());
	}

	@Test
	void breakBlockNodeUsesDeltaTimeAndClearsCracksOnStop() {
		BehaviorTreeEngineTest.FakeCompanionView view = new BehaviorTreeEngineTest.FakeCompanionView();
		Blackboard bb = new Blackboard();
		bb.set(CompanionMemoryKeys.TASK_TARGET_POS, new BlockPos3i(5, 64, 5));

		BreakBlockNode breakNode = new BreakBlockNode(CompanionMemoryKeys.TASK_TARGET_POS, true);

		// destroyProgressPerTick=0.1, deltaTicks=4 -> progress=0.4 (stage 4)
		assertEquals(BtStatus.RUNNING, breakNode.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 4L, 4L)));
		assertEquals(4, view.lastBreakStage);
		assertFalse(view.blockBroken);

		// Cancel via onStop -> must clear cracks (-1)
		breakNode.onStop(new BehaviorTreeEngineTest.TestCtx(view, bb, 8L, 4L));
		assertEquals(-1, view.lastBreakStage);

		// Resume fresh and break over 3 throttled ticks (4 + 4 + 4 = 12 * 0.1 = 1.2 >= 1.0)
		assertEquals(BtStatus.RUNNING, breakNode.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 12L, 4L)));
		assertEquals(BtStatus.RUNNING, breakNode.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 16L, 4L)));
		assertEquals(BtStatus.SUCCESS, breakNode.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 20L, 4L)));
		assertTrue(view.blockBroken);
		assertEquals(-1, view.lastBreakStage);
	}

	@Test
	void activeTaskBranchDynamicallyBuildsAndStopsSubtreeOnCancel() {
		AtomicInteger stopped = new AtomicInteger(0);
		CompanionTaskRegistry registry = new CompanionTaskRegistry();
		registry.register(new CompanionTaskDefinition(
				ChopWoodTask.ID, "Test", "Test", java.util.List.of(), java.util.Set.of(),
				inst -> new BtNode() {
					@Override public BtStatus tick(BtContext ctx) { return BtStatus.RUNNING; }
					@Override public void onStop(BtContext ctx) { stopped.incrementAndGet(); }
				}));

		BehaviorTreeEngineTest.FakeCompanionView view = new BehaviorTreeEngineTest.FakeCompanionView();
		Blackboard bb = new Blackboard();
		ActiveTaskBranchNode branch = new ActiveTaskBranchNode(registry);

		assertEquals(BtStatus.FAILURE, branch.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 0L, 4L)));

		view.activeTask = new TaskInstance(ChopWoodTask.ID, Map.of(), UUID.randomUUID(), 4L);
		assertEquals(BtStatus.RUNNING, branch.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 4L, 4L)));
		assertEquals(0, stopped.get());

		// Cancel active task -> ActiveTaskBranchNode must call onStop on the running subtree
		view.activeTask = null;
		assertEquals(BtStatus.FAILURE, branch.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 8L, 4L)));
		assertEquals(1, stopped.get());
	}

	@Test
	void taskQueueHandlesFifoAndCancel() {
		TaskQueueComponent queue = new TaskQueueComponent();
		UUID player = UUID.randomUUID();
		TaskInstance t1 = new TaskInstance(ChopWoodTask.ID, Map.of(), player, 1L);
		TaskInstance t2 = new TaskInstance(FindFoodTask.ID, Map.of(), player, 2L);

		assertTrue(queue.enqueue(t1));
		assertTrue(queue.enqueue(t2));
		assertEquals(t1, queue.activeTask().orElseThrow());
		assertEquals(1, queue.pendingCount());

		queue.completeActive("Done");
		assertEquals(t2, queue.activeTask().orElseThrow());
		assertEquals(0, queue.pendingCount());

		queue.clearAll();
		assertTrue(queue.activeTask().isEmpty());
	}

	@Test
	void moveToPosUsesEyeHeightForUpperLogsAndFailsEarlyWhenTooHigh() {
		BehaviorTreeEngineTest.FakeCompanionView view = new BehaviorTreeEngineTest.FakeCompanionView();
		view.x = 0.5;
		view.y = 64.0;
		view.z = 0.5;
		Blackboard bb = new Blackboard();
		MoveToPosNode move = new MoveToPosNode(CompanionMemoryKeys.TASK_TARGET_POS, 4.6, 1.12, 140L);

		// Overhead log 5 blocks above feet (dy = +5 -> center y = 69.5, eye y = 65.62 -> dist = 3.88 <= 4.6)
		bb.set(CompanionMemoryKeys.TASK_TARGET_POS, new BlockPos3i(0, 69, 0));
		assertEquals(BtStatus.SUCCESS, move.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 4L, 4L)),
				"Upper tree log 5 blocks above ground must be reachable from eye height");

		// Sky-high log 8 blocks above feet (eye dist = 6.88 > 4.6): stops early once settled underneath
		bb.set(CompanionMemoryKeys.TASK_TARGET_POS, new BlockPos3i(0, 72, 0));
		BtStatus last = BtStatus.RUNNING;
		for (long t = 8L; t <= 36L; t += 4L) {
			view.navigating = false;
			last = move.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, t, 4L));
			if (last != BtStatus.RUNNING) {
				break;
			}
		}
		assertEquals(BtStatus.FAILURE, last, "Unreachable sky-high log must fail quickly instead of freezing");
	}

	@Test
	void breakBlockNodeRefusesToBreakThroughSolidObstruction() {
		BehaviorTreeEngineTest.FakeCompanionView view = new BehaviorTreeEngineTest.FakeCompanionView();
		view.lineOfSight = false;
		Blackboard bb = new Blackboard();
		bb.set(CompanionMemoryKeys.TASK_TARGET_POS, new BlockPos3i(0, 63, 0));

		BreakBlockNode breakNode = new BreakBlockNode(CompanionMemoryKeys.TASK_TARGET_POS, false, false);
		assertEquals(BtStatus.FAILURE, breakNode.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 4L, 4L)));
		assertFalse(view.blockBroken, "Must NEVER break a block when line of sight is blocked");
	}

	@Test
	void findFoodExitsCleanlyWhenStuckBelowUnreachableChicken() {
		BehaviorTreeEngineTest.FakeCompanionView view = new BehaviorTreeEngineTest.FakeCompanionView() {
			@Override
			public java.util.Optional<FoodTarget> findSafeFoodTarget(double r) {
				// Chicken 5 blocks straight above a cave roof
				return java.util.Optional.of(new FoodTarget(
						FoodTarget.Kind.WILD_ANIMAL, new BlockPos3i(0, 69, 0), 777));
			}
		};
		view.x = 0.5;
		view.y = 64.0;
		view.z = 0.5;
		view.lineOfSight = false;

		TaskInstance inst = new TaskInstance(FindFoodTask.ID, Map.of("count", "2"), view.ownerUuid, 0L);
		view.activeTask = inst;
		BtNode tree = FindFoodTask.definition().buildSubtree(inst);
		Blackboard bb = new Blackboard();

		BtStatus status = BtStatus.RUNNING;
		for (long t = 4L; t <= 200L; t += 4L) {
			status = tree.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, t, 4L));
			if (status != BtStatus.RUNNING) {
				break;
			}
		}
		assertEquals(BtStatus.FAILURE, status, "FindFood must fail cleanly instead of hanging forever when stuck");
		assertTrue(view.activeTask().isEmpty(), "Failed FindFood task must clear activeTask");
	}
}
