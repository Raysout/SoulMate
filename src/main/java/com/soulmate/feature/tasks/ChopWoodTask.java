package com.soulmate.feature.tasks;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.SequenceNode;
import com.soulmate.ai.bt.leaf.BreakBlockNode;
import com.soulmate.ai.bt.leaf.CollectDropsNode;
import com.soulmate.ai.bt.leaf.DepositOrOfferItemsNode;
import com.soulmate.ai.bt.leaf.FrontierExploreHelper;
import com.soulmate.ai.bt.leaf.MoveToPosNode;
import com.soulmate.ai.bt.leaf.ReturnToOwnerNode;
import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.core.util.BudgetedBlockScanner;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reference Order #1: Chop natural tree logs (#minecraft:logs with natural non-persistent leaves),
 * pick up dropped logs/saplings, and bring them back to the owner.
 */
public final class ChopWoodTask {
	public static final Identifier ID = SoulMateMod.id("chop_wood");

	private ChopWoodTask() {
	}

	public static CompanionTaskDefinition definition() {
		return new CompanionTaskDefinition(
				ID,
				"Chop Wood",
				"Find natural trees nearby, chop logs safely (ignoring player houses), pick up drops, and deliver them.",
				List.of(TaskParamSpec.integer("count", 6, 1, 64, "Number of log blocks to chop")),
				Set.of(),
				ChopWoodTask::buildSubtree);
	}

	private static BtNode buildSubtree(TaskInstance task) {
		int targetCount = task.intParam("count", 6, 1, 64);
		return new ChopWoodLoopNode(targetCount);
	}

	private static final class ChopWoodLoopNode implements BtNode {
		private static final int SCAN_RADIUS_H = 14;
		private static final int SCAN_RADIUS_V = 8;

		private final int targetCount;
		private final BtNode harvestOneStep;
		private final BtNode collectAfterTreeStep;
		private final BtNode deliverWithCollectStep;
		private final BtNode deliverDirectStep;
		private final FrontierExploreHelper explorer = new FrontierExploreHelper();
		private final ReturnToOwnerNode returnOnFailStep = new ReturnToOwnerNode(3.2, 1.15, 500L);

		private BudgetedScanCursor scanCursor;
		private final Deque<BlockPos3i> activeTreeQueue = new ArrayDeque<>();
		private final Set<BlockPos3i> unreachableLogs = new HashSet<>();
		private Map<String, Integer> initialBagSnapshot;
		private int initialLogCount = 0;
		private BlockPos3i currentTarget;
		private BlockPos3i lastChoppedTarget;
		private int choppedCount = 0;
		private boolean collectingTreeDrops = false;
		private boolean delivering = false;
		private boolean deliveryNeedsCollect = true;
		private boolean returningAfterFailedExplore = false;

		ChopWoodLoopNode(int targetCount) {
			this.targetCount = targetCount;
			this.harvestOneStep = new SequenceNode(List.of(
					new MoveToPosNode(CompanionMemoryKeys.TASK_TARGET_POS, 4.8, 1.12, 240L, true, true),
					new BreakBlockNode(CompanionMemoryKeys.TASK_TARGET_POS, false, true)
			));
			this.collectAfterTreeStep = new CollectDropsNode(8.5, "#minecraft:logs", 1.15, 70L);
			this.deliverWithCollectStep = new SequenceNode(List.of(
					new CollectDropsNode(8.5, "#minecraft:logs", 1.15, 80L),
					new ReturnToOwnerNode(2.4, 1.15, 500L),
					DepositOrOfferItemsNode.localized(
							() -> initialBagSnapshot, "#minecraft:logs",
							"message.soulmate.task.chop_wood.done_items",
							"message.soulmate.task.chop_wood.done")
			));
			this.deliverDirectStep = new SequenceNode(List.of(
					new ReturnToOwnerNode(2.4, 1.15, 500L),
					DepositOrOfferItemsNode.localized(
							() -> initialBagSnapshot, "#minecraft:logs",
							"message.soulmate.task.chop_wood.done_items",
							"message.soulmate.task.chop_wood.done")
			));
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			CompanionView view = ctx.companion();
			if (initialBagSnapshot == null) {
				initialBagSnapshot = view.snapshotInventoryCounts();
				initialLogCount = view.countMatchingItems("#minecraft:logs");
			}
			if (returningAfterFailedExplore) {
				BtStatus ret = returnOnFailStep.tick(ctx);
				if (ret == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				returnOnFailStep.onStop(ctx);
				returningAfterFailedExplore = false;
				view.social().notifyOwnerLocalized(
						"message.soulmate.explore_not_found", explorer.effectiveRadiusUsed(), "wood");
				view.orders().failActiveTask("");
				return BtStatus.FAILURE;
			}
			if (delivering) {
				return (deliveryNeedsCollect ? deliverWithCollectStep : deliverDirectStep).tick(ctx);
			}
			if (collectingTreeDrops) {
				BtStatus collectStatus = collectAfterTreeStep.tick(ctx);
				if (collectStatus == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				collectAfterTreeStep.onStop(ctx);
				collectingTreeDrops = false;
			}
			if (choppedCount >= targetCount) {
				return beginDelivery(view, ctx);
			}

			if (currentTarget == null) {
				// 1. Drain the connected tree-trunk queue (bottom-to-top) so tall trunks & branches are felled completely
				long now = ctx.gameTime();
				var spatial = view.mind().spatialMemory();
				while (!activeTreeQueue.isEmpty() && currentTarget == null) {
					BlockPos3i queued = activeTreeQueue.pollFirst();
					if (!unreachableLogs.contains(queued)
							&& !spatial.isBlacklisted(queued, now)
							&& !view.isBlockAirOrReplaceable(queued.x(), queued.y(), queued.z())) {
						currentTarget = queued;
						ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, currentTarget);
					}
				}

				// 2. Fallback: adjacent log of the last chopped block
				if (currentTarget == null && lastChoppedTarget != null) {
					Optional<BlockPos3i> adjacent = view.findAdjacentNaturalLog(lastChoppedTarget);
					if (adjacent.isPresent()
							&& !unreachableLogs.contains(adjacent.get())
							&& !spatial.isBlacklisted(adjacent.get(), now)) {
						enqueueTreeLogs(view, adjacent.get());
						currentTarget = activeTreeQueue.pollFirst();
						if (currentTarget != null) {
							ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, currentTarget);
						}
					} else {
						lastChoppedTarget = null;
					}
				}

				// 3. Otherwise scan outward (or explore 50–100 blocks if local scan finds nothing!)
				if (currentTarget == null) {
					if (explorer.isActive() && scanCursor == null) {
						FrontierExploreHelper.StepOutcome outcome = explorer.tick(ctx);
						if (outcome == FrontierExploreHelper.StepOutcome.EXPLORING) {
							return BtStatus.RUNNING;
						}
						if (outcome == FrontierExploreHelper.StepOutcome.EXHAUSTED) {
							if (choppedCount > 0) {
								return beginDelivery(view, ctx);
							}
							returningAfterFailedExplore = true;
							return BtStatus.RUNNING;
						}
						// READY_TO_RESCAN: kick off a fresh fast local scan around our new position
						scanCursor = new BudgetedScanCursor(
								view.blockX(), view.blockY(), view.blockZ(), SCAN_RADIUS_H, SCAN_RADIUS_V);
					}
					if (scanCursor == null) {
						scanCursor = new BudgetedScanCursor(
								view.blockX(), view.blockY(), view.blockZ(), SCAN_RADIUS_H, SCAN_RADIUS_V);
					}
					int attempts = 0;
					while (currentTarget == null && !scanCursor.isCompleted() && attempts < 6) {
						attempts++;
						Optional<BlockPos3i> found = view.stepScanNaturalLog(
								scanCursor, BudgetedBlockScanner.DEFAULT_BUDGET);
						if (found.isEmpty()) {
							break;
						}
						if (!unreachableLogs.contains(found.get()) && !spatial.isBlacklisted(found.get(), now)) {
							enqueueTreeLogs(view, found.get());
							currentTarget = activeTreeQueue.pollFirst();
							if (currentTarget != null) {
								if (explorer.isActive()) {
									explorer.onTargetFound(ctx);
								}
								ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, currentTarget);
							}
						}
					}
					if (currentTarget == null) {
						if (scanCursor.isCompleted()) {
							if (explorer.isActive()) {
								scanCursor = null;
								return BtStatus.RUNNING;
							}
							if (explorer.tryStart(view, now, "logs", false)) {
								scanCursor = null;
								return BtStatus.RUNNING;
							}
							if (choppedCount > 0) {
								return beginDelivery(view, ctx);
							}
							if (explorer.effectiveRadiusUsed() > 0) {
								returningAfterFailedExplore = true;
								return BtStatus.RUNNING;
							}
							view.social().notifyOwnerLocalized("message.soulmate.task.chop_wood.none_found");
							view.orders().failActiveTask("");
							return BtStatus.FAILURE;
						}
						return BtStatus.RUNNING;
					}
				}
			}

			BtStatus status = harvestOneStep.tick(ctx);
			if (status == BtStatus.RUNNING) {
				return BtStatus.RUNNING;
			}
			harvestOneStep.onStop(ctx);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
			BlockPos3i finishedTarget = currentTarget;
			currentTarget = null;

			if (status == BtStatus.SUCCESS) {
				choppedCount++;
				lastChoppedTarget = finishedTarget;
				view.mind().spatialMemory().rememberResource("logs", finishedTarget, ctx.gameTime());
				ctx.blackboard().set(CompanionMemoryKeys.TASK_PROGRESS_COUNT, choppedCount);
				scanCursor = null; // Fresh scan near the current tree trunk if trunk finishes
				if (choppedCount >= targetCount) {
					return beginDelivery(view, ctx);
				}
				if (activeTreeQueue.isEmpty()) {
					collectingTreeDrops = true;
				}
			} else if (finishedTarget != null) {
				unreachableLogs.add(finishedTarget);
				view.mind().spatialMemory().blacklistPos(finishedTarget, 260L, ctx.gameTime());
				if (finishedTarget.equals(lastChoppedTarget)) {
					lastChoppedTarget = null;
				}
			}
			return BtStatus.RUNNING;
		}

		private void enqueueTreeLogs(CompanionView view, BlockPos3i seed) {
			activeTreeQueue.clear();
			for (BlockPos3i log : view.collectConnectedTreeLogs(seed, 48)) {
				if (!unreachableLogs.contains(log)) {
					activeTreeQueue.addLast(log);
				}
			}
		}

		private BtStatus beginDelivery(CompanionView view, BtContext ctx) {
			delivering = true;
			// Grab touch-range drops immediately; if we already hold the full target quota (and aren't on a scaffold),
			// deliver straight to the owner without waiting on stray drops!
			view.pickupNearbyItems(1.8);
			int gainedLogs = view.countMatchingItems("#minecraft:logs") - initialLogCount;
			deliveryNeedsCollect = view.isStandingOnOwnScaffold() || gainedLogs < targetCount;
			return (deliveryNeedsCollect ? deliverWithCollectStep : deliverDirectStep).tick(ctx);
		}

		@Override
		public void onPause(BtContext ctx) {
			// Suspend active locomotion/breaking while preserving choppedCount, initialBagSnapshot, activeTreeQueue & explore route
			harvestOneStep.onStop(ctx);
			collectAfterTreeStep.onStop(ctx);
			deliverWithCollectStep.onStop(ctx);
			deliverDirectStep.onStop(ctx);
			returnOnFailStep.onStop(ctx);
			explorer.onPause(ctx);
			ctx.companion().motor().stop();
		}

		@Override
		public void onStop(BtContext ctx) {
			harvestOneStep.onStop(ctx);
			collectAfterTreeStep.onStop(ctx);
			deliverWithCollectStep.onStop(ctx);
			deliverDirectStep.onStop(ctx);
			returnOnFailStep.onStop(ctx);
			explorer.reset(ctx);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_PROGRESS_COUNT);
			scanCursor = null;
			activeTreeQueue.clear();
			initialBagSnapshot = null;
			initialLogCount = 0;
			currentTarget = null;
			lastChoppedTarget = null;
			unreachableLogs.clear();
			collectingTreeDrops = false;
			delivering = false;
			deliveryNeedsCollect = true;
			returningAfterFailedExplore = false;
		}
	}
}
