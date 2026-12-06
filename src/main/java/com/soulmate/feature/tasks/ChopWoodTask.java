package com.soulmate.feature.tasks;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.SequenceNode;
import com.soulmate.ai.bt.leaf.BreakBlockNode;
import com.soulmate.ai.bt.leaf.DepositOrOfferItemsNode;
import com.soulmate.ai.bt.leaf.MoveToPosNode;
import com.soulmate.ai.bt.leaf.PickupNearbyItemsNode;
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
		private final BtNode deliverStep;

		private BudgetedScanCursor scanCursor;
		private final Set<BlockPos3i> unreachableLogs = new HashSet<>();
		private Map<String, Integer> initialBagSnapshot;
		private BlockPos3i currentTarget;
		private BlockPos3i lastChoppedTarget;
		private int choppedCount = 0;
		private boolean delivering = false;

		ChopWoodLoopNode(int targetCount) {
			this.targetCount = targetCount;
			this.harvestOneStep = new SequenceNode(List.of(
					new MoveToPosNode(CompanionMemoryKeys.TASK_TARGET_POS, 4.8, 1.12, 140L, true, true),
					new BreakBlockNode(CompanionMemoryKeys.TASK_TARGET_POS, false, true),
					new PickupNearbyItemsNode(4.5)
			));
			this.deliverStep = new SequenceNode(List.of(
					new ReturnToOwnerNode(3.2, 1.15, 160L),
					new DepositOrOfferItemsNode(() -> initialBagSnapshot, "#minecraft:logs", "Finished chopping wood")
			));
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			CompanionView view = ctx.companion();
			if (initialBagSnapshot == null) {
				initialBagSnapshot = view.snapshotInventoryCounts();
			}
			if (delivering) {
				return deliverStep.tick(ctx);
			}
			if (choppedCount >= targetCount) {
				delivering = true;
				return deliverStep.tick(ctx);
			}

			if (currentTarget == null) {
				// 1. Continue chopping the same tree trunk immediately (zero scanning delay!)
				if (lastChoppedTarget != null) {
					Optional<BlockPos3i> adjacent = view.findAdjacentNaturalLog(lastChoppedTarget);
					if (adjacent.isPresent() && !unreachableLogs.contains(adjacent.get())) {
						currentTarget = adjacent.get();
						ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, currentTarget);
					} else {
						lastChoppedTarget = null;
					}
				}

				// 2. Otherwise scan outward, skipping any already-marked unreachable logs immediately within budget
				if (currentTarget == null) {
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
						if (!unreachableLogs.contains(found.get())) {
							currentTarget = found.get();
							ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, currentTarget);
						}
					}
					if (currentTarget == null) {
						if (scanCursor.isCompleted()) {
							if (choppedCount > 0) {
								delivering = true;
								return deliverStep.tick(ctx);
							}
							view.failActiveTask("Couldn't find any reachable natural trees nearby.");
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
				ctx.blackboard().set(CompanionMemoryKeys.TASK_PROGRESS_COUNT, choppedCount);
				scanCursor = null; // Fresh scan near the current tree trunk if trunk finishes
			} else if (finishedTarget != null) {
				unreachableLogs.add(finishedTarget);
				if (finishedTarget.equals(lastChoppedTarget)) {
					lastChoppedTarget = null;
				}
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			harvestOneStep.onStop(ctx);
			deliverStep.onStop(ctx);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_PROGRESS_COUNT);
			scanCursor = null;
			initialBagSnapshot = null;
			currentTarget = null;
			lastChoppedTarget = null;
			unreachableLogs.clear();
			delivering = false;
		}
	}
}
