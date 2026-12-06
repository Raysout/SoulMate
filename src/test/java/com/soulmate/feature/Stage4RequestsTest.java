package com.soulmate.feature;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.BehaviorTreeEngineTest;
import com.soulmate.ai.bt.RootCompanionTreeFactory;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.bt.engine.Blackboard;
import com.soulmate.ai.bt.leaf.ActiveRequestBranchNode;
import com.soulmate.ai.bt.leaf.ActiveTaskBranchNode;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.request.RequestContext;
import com.soulmate.api.request.RequestInstance;
import com.soulmate.api.request.RequestResult;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.feature.requests.AskForHelpRequest;
import com.soulmate.feature.requests.AskForItemRequest;
import com.soulmate.feature.requests.AskToGatherRequest;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.registry.BehaviorBranchRegistry;
import com.soulmate.registry.CompanionTaskRegistry;
import com.soulmate.registry.RequestHandlerRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Stage4RequestsTest {
	@Test
	void requestRegistryNormalizesParamsRejectsDuplicatesAndBuildsAiSchema() {
		RequestHandlerRegistry registry = new RequestHandlerRegistry();
		registry.register(new AskForItemRequest());
		registry.register(new AskForHelpRequest());
		registry.register(new AskToGatherRequest());

		assertEquals(3, registry.size());
		assertThrows(IllegalArgumentException.class, () -> registry.register(new AskForItemRequest()));

		CompanionRequestHandler itemHandler = registry.get(AskForItemRequest.ID).orElseThrow();
		Map<String, String> normalized = itemHandler.normalizeParams(Map.of("item", "  food ", "count", "999"));
		assertEquals("food", normalized.get("item"));
		assertEquals("64", normalized.get("count"));

		String schema = registry.buildAiRequestSchemaSummary();
		assertTrue(schema.contains("soulmate:ask_for_item"));
		assertTrue(schema.contains("soulmate:ask_for_help"));
		assertTrue(schema.contains("soulmate:ask_to_gather"));
	}

	@Test
	void askForItemDeclinesWhenEmptyAndDeliversWhenPresent() {
		AskForItemRequest handler = new AskForItemRequest();
		BehaviorTreeEngineTest.FakeCompanionView view = new BehaviorTreeEngineTest.FakeCompanionView();
		view.ownerX = 1.0;

		// Missing food -> polite decline + FindFoodTask suggestion
		RequestInstance emptyReq = new RequestInstance(
				AskForItemRequest.ID, Map.of("item", "food", "count", "3"), view.ownerUuid, 10L);
		RequestResult declined = handler.evaluate(new RequestContext(view, emptyReq, 10L));
		assertEquals(RequestResult.Outcome.DECLINED, declined.outcome());
		assertEquals(VoiceEvent.DECLINE, declined.voiceEvent());
		assertEquals(FindFoodTask.ID, declined.suggestedTaskId().orElseThrow());

		// Has 5 food items -> ACCEPTED_ASYNC and subtree delivers 3 items
		view.matchingItemCount = 5;
		RequestResult accepted = handler.evaluate(new RequestContext(view, emptyReq, 20L));
		assertEquals(RequestResult.Outcome.ACCEPTED_ASYNC, accepted.outcome());
		assertEquals(VoiceEvent.AGREE, accepted.voiceEvent());
		BtNode subtree = accepted.followUpSubtree().orElseThrow();

		view.activeRequest = new ActiveRequest(emptyReq, subtree);
		ActiveRequestBranchNode branch = new ActiveRequestBranchNode();
		Blackboard bb = new Blackboard();
		// Tick at 24L: physically tosses 3 items toward owner and holds gaze briefly while items fly
		assertEquals(BtStatus.RUNNING, branch.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 24L, 4L)));
		assertEquals(3, view.transferredMatchingItems);
		assertEquals(2, view.matchingItemCount);
		// Tick at 40L (+16 ticks): catch pause finishes and request completes cleanly
		assertEquals(BtStatus.SUCCESS, branch.tick(new BehaviorTreeEngineTest.TestCtx(view, bb, 40L, 4L)));
		assertTrue(view.activeRequest().isEmpty());
	}

	@Test
	void askForHelpPreemptsActiveTaskAtPriority200AndUsesDeltaTicks() {
		AtomicInteger taskStopped = new AtomicInteger(0);
		CompanionTaskRegistry tasks = new CompanionTaskRegistry();
		tasks.register(new CompanionTaskDefinition(
				ChopWoodTask.ID, "Chop", "Chop", List.of(), Set.of(),
				inst -> new BtNode() {
					@Override public BtStatus tick(BtContext ctx) { return BtStatus.RUNNING; }
					@Override public void onStop(BtContext ctx) { taskStopped.incrementAndGet(); }
				}));

		BehaviorBranchRegistry branches = new BehaviorBranchRegistry();
		branches.register(new BehaviorBranch(SoulMateMod.id("active_request"), 200, ActiveRequestBranchNode::new));
		branches.register(new BehaviorBranch(SoulMateMod.id("active_task"), 300, () -> new ActiveTaskBranchNode(tasks)));

		BehaviorTreeRunner runner = new BehaviorTreeRunner(RootCompanionTreeFactory.create(branches), List.of());
		BehaviorTreeEngineTest.FakeCompanionView view = new BehaviorTreeEngineTest.FakeCompanionView();
		view.ownerX = 1.0;
		view.activeTask = new TaskInstance(ChopWoodTask.ID, Map.of(), view.ownerUuid, 0L);

		// Tick 0: ActiveTask (priority 300) is running
		runner.tick(view, 0L);
		assertEquals(SoulMateMod.id("active_task"), runner.debugger().activeBranchId());
		assertEquals(0, taskStopped.get());

		// Submit AskForHelpRequest (duration=2s = 40 ticks) -> Priority 200 preempts ActiveTask with onStop()
		AskForHelpRequest helpHandler = new AskForHelpRequest();
		RequestInstance helpReq = new RequestInstance(
				AskForHelpRequest.ID, Map.of("duration", "2"), view.ownerUuid, 4L);
		RequestResult res = helpHandler.evaluate(new RequestContext(view, helpReq, 4L));
		view.activeRequest = new ActiveRequest(helpReq, res.followUpSubtree().orElseThrow());

		runner.tick(view, 4L);
		assertEquals(SoulMateMod.id("active_request"), runner.debugger().activeBranchId());
		assertEquals(1, taskStopped.get(), "ActiveTask must receive onStop() when preempted by ActiveRequest");

		// Advance 40 ticks in 4-tick LOD steps -> CoverOwnerNode completes cleanly using deltaTicks
		for (long t = 8L; t <= 44L; t += 4L) {
			runner.tick(view, t);
		}
		assertTrue(view.activeRequest().isEmpty(), "AskForHelpRequest should finish after 40 ticks");

		// Next tick resumes ActiveTask automatically
		runner.tick(view, 48L);
		assertEquals(SoulMateMod.id("active_task"), runner.debugger().activeBranchId());
	}

	@Test
	void askToGatherBridgesRequestToTaskQueue() {
		AskToGatherRequest handler = new AskToGatherRequest();
		BehaviorTreeEngineTest.FakeCompanionView view = new BehaviorTreeEngineTest.FakeCompanionView();

		RequestInstance woodReq = new RequestInstance(
				AskToGatherRequest.ID, Map.of("resource", "wood", "count", "6"), UUID.randomUUID(), 10L);
		RequestResult woodRes = handler.evaluate(new RequestContext(view, woodReq, 10L));
		assertEquals(RequestResult.Outcome.FULFILLED, woodRes.outcome());
		assertEquals(ChopWoodTask.ID, view.lastEnqueuedTaskId);
		assertEquals("6", view.lastEnqueuedTaskParams.get("count"));

		RequestInstance foodReq = new RequestInstance(
				AskToGatherRequest.ID, Map.of("resource", "food", "count", "3"), UUID.randomUUID(), 20L);
		assertEquals(RequestResult.Outcome.FULFILLED, handler.evaluate(new RequestContext(view, foodReq, 20L)).outcome());
		assertEquals(FindFoodTask.ID, view.lastEnqueuedTaskId);

		RequestInstance stoneReq = new RequestInstance(
				AskToGatherRequest.ID, Map.of("resource", "stone", "count", "5"), UUID.randomUUID(), 30L);
		assertEquals(RequestResult.Outcome.FULFILLED, handler.evaluate(new RequestContext(view, stoneReq, 30L)).outcome());
		assertEquals(MineBlocksTask.ID, view.lastEnqueuedTaskId);
		assertEquals("minecraft:stone", view.lastEnqueuedTaskParams.get("target"));

		// Queue full -> graceful decline
		view.enqueueAllowed = false;
		RequestResult declined = handler.evaluate(new RequestContext(view, woodReq, 40L));
		assertEquals(RequestResult.Outcome.DECLINED, declined.outcome());
		assertEquals(VoiceEvent.DECLINE, declined.voiceEvent());
	}
}
