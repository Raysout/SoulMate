package com.soulmate.feature.tasks;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.SequenceNode;
import com.soulmate.ai.bt.leaf.CollectDropsNode;
import com.soulmate.ai.bt.leaf.DepositOrOfferItemsNode;
import com.soulmate.ai.bt.leaf.MoveToPosNode;
import com.soulmate.ai.bt.leaf.ReturnToOwnerNode;
import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.task.TaskParamSpec;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reference Order #2: Gather edible food safely (priority: dropped food -> ripe crops with replant -> wild animals).
 * Never breaks fences or attacks named, tamed, leashed, or fenced player livestock.
 */
public final class FindFoodTask {
	public static final Identifier ID = SoulMateMod.id("find_food");

	private FindFoodTask() {
	}

	public static CompanionTaskDefinition definition() {
		return new CompanionTaskDefinition(
				ID,
				"Find Food",
				"Gather edible food nearby (dropped items, ripe crops with replanting, or wild animals).",
				List.of(TaskParamSpec.integer("count", 4, 1, 32, "Target amount of food items to gather")),
				Set.of(),
				FindFoodTask::buildSubtree);
	}

	private static BtNode buildSubtree(TaskInstance task) {
		int targetCount = task.intParam("count", 4, 1, 32);
		return new FindFoodLoopNode(targetCount);
	}

	private static final class FindFoodLoopNode implements BtNode {
		private static final double SEARCH_RADIUS = 16.0;
		private static final long MAX_TASK_TICKS = 600L;
		private static final int MAX_CONSECUTIVE_FAILURES = 3;

		private final int targetCount;
		private final MoveToPosNode moveToTarget;
		private final MoveToPosNode moveToDrop;
		private final CollectDropsNode collectFoodDrops;
		private final BtNode deliverStep;

		private FoodTarget activeTarget;
		private Map<String, Integer> initialBagSnapshot;
		private int startingEdibleCount = -1;
		private long startedAtGameTime = Long.MIN_VALUE;
		private int consecutiveFailures = 0;
		private boolean collectingDrops = false;
		private boolean delivering = false;

		FindFoodLoopNode(int targetCount) {
			this.targetCount = targetCount;
			this.moveToTarget = new MoveToPosNode(CompanionMemoryKeys.TASK_TARGET_POS, 2.6, 1.12, 120L, true, true);
			this.moveToDrop = new MoveToPosNode(CompanionMemoryKeys.TASK_TARGET_POS, 1.4, 1.15, 120L, false, true);
			this.collectFoodDrops = new CollectDropsNode(6.0, "food", 1.15, 65L);
			this.deliverStep = new SequenceNode(List.of(
					new ReturnToOwnerNode(2.4, 1.15, 180L),
					new DepositOrOfferItemsNode(() -> initialBagSnapshot, "food", "Finished gathering food")
			));
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			CompanionView view = ctx.companion();
			long now = ctx.gameTime();
			if (startingEdibleCount < 0) {
				initialBagSnapshot = view.snapshotInventoryCounts();
				startingEdibleCount = view.edibleItemCount();
				startedAtGameTime = now;
			}
			if (delivering) {
				return deliverStep.tick(ctx);
			}
			if (collectingDrops) {
				BtStatus collectStatus = collectFoodDrops.tick(ctx);
				if (collectStatus == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				collectFoodDrops.onStop(ctx);
				collectingDrops = false;
			}

			int gained = Math.max(0, view.edibleItemCount() - startingEdibleCount);
			ctx.blackboard().set(CompanionMemoryKeys.TASK_PROGRESS_COUNT, gained);
			if (gained >= targetCount || now - startedAtGameTime >= MAX_TASK_TICKS) {
				if (gained > 0) {
					delivering = true;
					return deliverStep.tick(ctx);
				}
				view.failActiveTask("Couldn't reach any safe food nearby.");
				return BtStatus.FAILURE;
			}

			if (activeTarget == null) {
				Optional<FoodTarget> found = view.findSafeFoodTarget(SEARCH_RADIUS);
				if (found.isEmpty()) {
					if (gained > 0) {
						delivering = true;
						return deliverStep.tick(ctx);
					}
					view.failActiveTask("Couldn't find any reachable safe food nearby.");
					return BtStatus.FAILURE;
				}
				activeTarget = found.get();
				ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, activeTarget.pos());
			}

			MoveToPosNode activeMover = activeTarget.kind() == FoodTarget.Kind.DROPPED_ITEM ? moveToDrop : moveToTarget;
			BtStatus moveStatus = activeMover.tick(ctx);
			if (moveStatus == BtStatus.RUNNING) {
				return BtStatus.RUNNING;
			}
			activeMover.onStop(ctx);

			if (moveStatus == BtStatus.SUCCESS) {
				consecutiveFailures = 0;
				switch (activeTarget.kind()) {
					case DROPPED_ITEM -> view.pickupNearbyItems(1.7);
					case RIPE_CROP -> {
						view.harvestRipeCropAndReplant(
								activeTarget.pos().x(), activeTarget.pos().y(), activeTarget.pos().z());
						collectingDrops = true;
					}
					case WILD_ANIMAL -> {
						view.huntWildFoodTarget(activeTarget.entityId());
						collectingDrops = true;
					}
				}
			} else {
				consecutiveFailures++;
				if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
					ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
					activeTarget = null;
					if (gained > 0) {
						delivering = true;
						return deliverStep.tick(ctx);
					}
					view.failActiveTask("Couldn't reach the food from here.");
					return BtStatus.FAILURE;
				}
			}

			ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
			activeTarget = null;
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			moveToTarget.onStop(ctx);
			moveToDrop.onStop(ctx);
			collectFoodDrops.onStop(ctx);
			deliverStep.onStop(ctx);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_PROGRESS_COUNT);
			activeTarget = null;
			initialBagSnapshot = null;
			consecutiveFailures = 0;
			collectingDrops = false;
			delivering = false;
		}
	}
}
