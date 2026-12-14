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

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reference Order #3: Mine specific blocks or block tags (e.g. {@code minecraft:stone} or {@code #minecraft:iron_ores}).
 * Verifies required tool tier before breaking so blocks are never wasted without drops.
 */
public final class MineBlocksTask {
	public static final Identifier ID = SoulMateMod.id("mine_blocks");

	private MineBlocksTask() {
	}

	public static CompanionTaskDefinition definition() {
		return new CompanionTaskDefinition(
				ID,
				"Mine Blocks",
				"Find and mine matching blocks or block tags using the right tool, then deliver the drops.",
				List.of(
						TaskParamSpec.blockOrTag("target", "minecraft:stone", "Block ID or #tag (e.g. minecraft:stone, #minecraft:iron_ores)"),
						TaskParamSpec.integer("count", 6, 1, 64, "Number of blocks to mine")
				),
				Set.of(),
				MineBlocksTask::buildSubtree);
	}

	private static BtNode buildSubtree(TaskInstance task) {
		String targetSpec = task.stringParam("target", "minecraft:stone");
		int count = task.intParam("count", 6, 1, 64);
		return new MineBlocksLoopNode(targetSpec, count);
	}

	private static final class MineBlocksLoopNode implements BtNode {
		private static final int SCAN_RADIUS_H = 12;
		private static final int SCAN_RADIUS_V = 6;

		private final String targetSpec;
		private final int targetCount;
		private final MoveToPosNode moveStep;
		private final MoveToPosNode chestMoveStep;
		private final BreakBlockNode breakStep;
		private final CollectDropsNode collectStep;
		private final BtNode deliverStep;
		private final FrontierExploreHelper explorer = new FrontierExploreHelper();
		private final ReturnToOwnerNode returnOnFailStep = new ReturnToOwnerNode(3.2, 1.15, 500L);

		private BudgetedScanCursor scanCursor;
		private final Set<BlockPos3i> unreachableBlocks = new HashSet<>();
		private Map<String, Integer> initialBagSnapshot;
		private BlockPos3i currentTarget;
		private BlockPos3i toolChestTarget;
		private BlockPos3i borrowedToolChest;
		private String borrowedToolItemId;
		private BlockPos3i lastMinedTarget;
		private int minedCount = 0;
		private boolean inBreakPhase = false;
		private boolean collectingDrops = false;
		private boolean returningBorrowedTool = false;
		private boolean delivering = false;
		private boolean returningAfterFailedExplore = false;

		MineBlocksLoopNode(String targetSpec, int targetCount) {
			this.targetSpec = targetSpec;
			this.targetCount = targetCount;
			this.moveStep = new MoveToPosNode(CompanionMemoryKeys.TASK_TARGET_POS, 4.8, 1.12, 140L, true, false);
			this.chestMoveStep = new MoveToPosNode(CompanionMemoryKeys.TASK_CHEST_POS, 2.8, 1.15, 180L, false, false);
			this.breakStep = new BreakBlockNode(CompanionMemoryKeys.TASK_TARGET_POS, true, false);
			this.collectStep = new CollectDropsNode(6.5, "", 1.15, 70L);
			this.deliverStep = new SequenceNode(List.of(
					new CollectDropsNode(6.5, "", 1.15, 70L),
					new ReturnToOwnerNode(2.4, 1.15, 500L),
					DepositOrOfferItemsNode.localized(
							() -> initialBagSnapshot, "",
							"message.soulmate.task.mine_blocks.done_items",
							"message.soulmate.task.mine_blocks.done",
							targetSpec)
			));
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			CompanionView view = ctx.companion();
			if (initialBagSnapshot == null) {
				initialBagSnapshot = view.snapshotInventoryCounts();
			}
			if (returningAfterFailedExplore) {
				BtStatus ret = returnOnFailStep.tick(ctx);
				if (ret == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				returnOnFailStep.onStop(ctx);
				returningAfterFailedExplore = false;
				view.social().notifyOwnerLocalized(
						"message.soulmate.explore_not_found", explorer.effectiveRadiusUsed(), targetSpec);
				view.orders().failActiveTask("");
				return BtStatus.FAILURE;
			}
			if (returningBorrowedTool) {
				if (borrowedToolChest == null || borrowedToolItemId == null || borrowedToolItemId.isBlank()) {
					returningBorrowedTool = false;
					delivering = true;
					return deliverStep.tick(ctx);
				}
				ctx.blackboard().set(CompanionMemoryKeys.TASK_CHEST_POS, borrowedToolChest);
				BtStatus chestWalk = chestMoveStep.tick(ctx);
				if (chestWalk == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				chestMoveStep.onStop(ctx);
				if (chestWalk == BtStatus.SUCCESS) {
					if (!view.body().focusWorldAction(
							borrowedToolChest.x() + 0.5, borrowedToolChest.y() + 0.5, borrowedToolChest.z() + 0.5)) {
						return BtStatus.RUNNING;
					}
					view.body().swingHand();
					view.bag().returnBorrowedToolToChest(
							borrowedToolChest.x(), borrowedToolChest.y(), borrowedToolChest.z(), borrowedToolItemId);
				}
				ctx.blackboard().remove(CompanionMemoryKeys.TASK_CHEST_POS);
				borrowedToolChest = null;
				borrowedToolItemId = null;
				returningBorrowedTool = false;
				delivering = true;
				return deliverStep.tick(ctx);
			}
			if (delivering) {
				return deliverStep.tick(ctx);
			}
			if (collectingDrops) {
				BtStatus collectStatus = collectStep.tick(ctx);
				if (collectStatus == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				collectStep.onStop(ctx);
				collectingDrops = false;
			}
			if (minedCount >= targetCount) {
				return beginDeliveryOrToolReturn(ctx);
			}

			if (currentTarget == null) {
				long now = ctx.gameTime();
				var spatial = view.mind().spatialMemory();
				// 1. Continue mining contiguous matching blocks right behind/beside the block just broken!
				if (lastMinedTarget != null) {
					Optional<BlockPos3i> adjacent = view.findAdjacentTargetBlock(lastMinedTarget, targetSpec);
					if (adjacent.isPresent()
							&& !unreachableBlocks.contains(adjacent.get())
							&& !spatial.isBlacklisted(adjacent.get(), now)) {
						currentTarget = adjacent.get();
						inBreakPhase = false;
						ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, currentTarget);
					} else {
						lastMinedTarget = null;
					}
				}

				// 2. Otherwise scan outward (or actively explore 50–100 blocks if local scan finds nothing)
				if (currentTarget == null) {
					if (explorer.isActive() && scanCursor == null) {
						FrontierExploreHelper.StepOutcome outcome = explorer.tick(ctx);
						if (outcome == FrontierExploreHelper.StepOutcome.EXPLORING) {
							return BtStatus.RUNNING;
						}
						if (outcome == FrontierExploreHelper.StepOutcome.EXHAUSTED) {
							if (minedCount > 0) {
								return beginDeliveryOrToolReturn(ctx);
							}
							returningAfterFailedExplore = true;
							return BtStatus.RUNNING;
						}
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
						Optional<BlockPos3i> found = view.stepScanTargetBlock(
								scanCursor, targetSpec, BudgetedBlockScanner.DEFAULT_BUDGET);
						if (found.isEmpty()) {
							break;
						}
						if (!unreachableBlocks.contains(found.get()) && !spatial.isBlacklisted(found.get(), now)) {
							currentTarget = found.get();
							inBreakPhase = false;
							if (explorer.isActive()) {
								explorer.onTargetFound(ctx);
							}
							ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, currentTarget);
						}
					}
					if (currentTarget == null) {
						if (scanCursor.isCompleted()) {
							if (explorer.isActive()) {
								scanCursor = null;
								return BtStatus.RUNNING;
							}
							if (explorer.tryStart(view, now, targetSpec, true)) {
								scanCursor = null;
								return BtStatus.RUNNING;
							}
							if (minedCount > 0) {
								return beginDeliveryOrToolReturn(ctx);
							}
							if (explorer.effectiveRadiusUsed() > 0) {
								returningAfterFailedExplore = true;
								return BtStatus.RUNNING;
							}
							view.social().notifyOwnerLocalized("message.soulmate.task.mine_blocks.none_found", targetSpec);
							view.orders().failActiveTask("");
							return BtStatus.FAILURE;
						}
						return BtStatus.RUNNING;
					}
				}
			}

			// Physical Mini-GOAP sub-phase: walk to remembered/nearby base chest via 3D A*, face it, and take the tool
			if (toolChestTarget != null && currentTarget != null) {
				BtStatus chestWalk = chestMoveStep.tick(ctx);
				if (chestWalk == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				chestMoveStep.onStop(ctx);
				if (chestWalk == BtStatus.FAILURE) {
					clearToolChest(ctx);
					clearCurrentTarget(ctx);
					view.social().notifyOwnerLocalized("message.soulmate.missing_tool", targetSpec);
					view.orders().failActiveTask("");
					return BtStatus.FAILURE;
				}
				if (!view.body().focusWorldAction(
						toolChestTarget.x() + 0.5, toolChestTarget.y() + 0.5, toolChestTarget.z() + 0.5)) {
					return BtStatus.RUNNING;
				}
				view.body().swingHand();
				BlockPos3i sourceChest = toolChestTarget;
				Optional<String> borrowed = view.bag().borrowHarvestToolFromChest(
						sourceChest.x(), sourceChest.y(), sourceChest.z(),
						currentTarget.x(), currentTarget.y(), currentTarget.z());
				clearToolChest(ctx);
				if (borrowed.isEmpty() || !view.canHarvestBlock(currentTarget.x(), currentTarget.y(), currentTarget.z())) {
					clearCurrentTarget(ctx);
					view.social().notifyOwnerLocalized("message.soulmate.missing_tool", targetSpec);
					view.orders().failActiveTask("");
					return BtStatus.FAILURE;
				}
				if (!borrowed.get().isBlank()) {
					borrowedToolChest = sourceChest;
					borrowedToolItemId = borrowed.get();
				}
				return BtStatus.RUNNING;
			}

			if (!inBreakPhase) {
				// Pre-check harvest tool before walking to the ore so we fetch from a base chest first when needed
				view.equipBestToolFor(currentTarget.x(), currentTarget.y(), currentTarget.z());
				if (!view.canHarvestBlock(currentTarget.x(), currentTarget.y(), currentTarget.z())) {
					Optional<BlockPos3i> chestOpt = view.bag().findChestWithHarvestTool(
							currentTarget.x(), currentTarget.y(), currentTarget.z());
					if (chestOpt.isPresent()) {
						toolChestTarget = chestOpt.get();
						ctx.blackboard().set(CompanionMemoryKeys.TASK_CHEST_POS, toolChestTarget);
						return BtStatus.RUNNING;
					}
					clearCurrentTarget(ctx);
					view.social().notifyOwnerLocalized("message.soulmate.missing_tool", targetSpec);
					view.orders().failActiveTask("");
					return BtStatus.FAILURE;
				}
				BtStatus moveStatus = moveStep.tick(ctx);
				if (moveStatus == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				moveStep.onStop(ctx);
				if (moveStatus == BtStatus.FAILURE) {
					unreachableBlocks.add(currentTarget);
					view.mind().spatialMemory().blacklistPos(currentTarget, 260L, ctx.gameTime());
					clearCurrentTarget(ctx);
					return BtStatus.RUNNING;
				}
				view.equipBestToolFor(currentTarget.x(), currentTarget.y(), currentTarget.z());
				if (!view.canHarvestBlock(currentTarget.x(), currentTarget.y(), currentTarget.z())) {
					clearCurrentTarget(ctx);
					view.social().notifyOwnerLocalized("message.soulmate.missing_tool", targetSpec);
					view.orders().failActiveTask("");
					return BtStatus.FAILURE;
				}
				inBreakPhase = true;
			}

			BtStatus breakStatus = breakStep.tick(ctx);
			if (breakStatus == BtStatus.RUNNING) {
				return BtStatus.RUNNING;
			}
			breakStep.onStop(ctx);
			if (breakStatus == BtStatus.SUCCESS) {
				minedCount++;
				lastMinedTarget = currentTarget;
				view.mind().spatialMemory().rememberResource(targetSpec, currentTarget, ctx.gameTime());
				ctx.blackboard().set(CompanionMemoryKeys.TASK_PROGRESS_COUNT, minedCount);
				scanCursor = null;
				if (minedCount < targetCount) {
					collectingDrops = true;
				}
			} else if (currentTarget != null) {
				unreachableBlocks.add(currentTarget);
				view.mind().spatialMemory().blacklistPos(currentTarget, 260L, ctx.gameTime());
			}
			clearCurrentTarget(ctx);
			return BtStatus.RUNNING;
		}

		private BtStatus beginDeliveryOrToolReturn(BtContext ctx) {
			if (borrowedToolChest != null && borrowedToolItemId != null && !borrowedToolItemId.isBlank()) {
				returningBorrowedTool = true;
				ctx.blackboard().set(CompanionMemoryKeys.TASK_CHEST_POS, borrowedToolChest);
				return BtStatus.RUNNING;
			}
			delivering = true;
			return deliverStep.tick(ctx);
		}

		private void clearToolChest(BtContext ctx) {
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_CHEST_POS);
			toolChestTarget = null;
		}

		private void clearCurrentTarget(BtContext ctx) {
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
			currentTarget = null;
			inBreakPhase = false;
		}

		@Override
		public void onPause(BtContext ctx) {
			// Suspend active locomotion/breaking while preserving minedCount, initialBagSnapshot, vein anchor & explore route
			moveStep.onStop(ctx);
			chestMoveStep.onStop(ctx);
			breakStep.onStop(ctx);
			collectStep.onStop(ctx);
			deliverStep.onStop(ctx);
			returnOnFailStep.onStop(ctx);
			explorer.onPause(ctx);
			ctx.companion().motor().stop();
		}

		@Override
		public void onStop(BtContext ctx) {
			moveStep.onStop(ctx);
			chestMoveStep.onStop(ctx);
			breakStep.onStop(ctx);
			collectStep.onStop(ctx);
			deliverStep.onStop(ctx);
			returnOnFailStep.onStop(ctx);
			explorer.reset(ctx);
			clearToolChest(ctx);
			clearCurrentTarget(ctx);
			borrowedToolChest = null;
			borrowedToolItemId = null;
			returningBorrowedTool = false;
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_PROGRESS_COUNT);
			scanCursor = null;
			initialBagSnapshot = null;
			lastMinedTarget = null;
			unreachableBlocks.clear();
			collectingDrops = false;
			delivering = false;
			returningAfterFailedExplore = false;
		}
	}
}
