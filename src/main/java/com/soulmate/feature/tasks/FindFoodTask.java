package com.soulmate.feature.tasks;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.SequenceNode;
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
		private static final long HUNT_ATTACK_COOLDOWN_TICKS = 10L;

		private final int targetCount;
		private final MoveToPosNode moveToTarget;
		private final MoveToPosNode moveToDrop;
		private final CollectDropsNode collectFoodDrops;
		private final BtNode deliverStep;
		private final FrontierExploreHelper explorer = new FrontierExploreHelper();
		private final ReturnToOwnerNode returnOnFailStep = new ReturnToOwnerNode(3.2, 1.15, 500L);

		private FoodTarget activeTarget;
		private boolean targetLiveTracked = false;
		private Map<String, Integer> initialBagSnapshot;
		private int startingEdibleCount = -1;
		private long startedAtGameTime = Long.MIN_VALUE;
		private long lastHuntStrikeTick = Long.MIN_VALUE;
		private int consecutiveFailures = 0;
		private boolean collectingDrops = false;
		private boolean delivering = false;
		private boolean returningAfterFailedExplore = false;

		FindFoodLoopNode(int targetCount) {
			this.targetCount = targetCount;
			this.moveToTarget = new MoveToPosNode(CompanionMemoryKeys.TASK_TARGET_POS, 2.8, 1.15, 120L, true, true);
			this.moveToDrop = new MoveToPosNode(CompanionMemoryKeys.TASK_TARGET_POS, 1.4, 1.15, 120L, false, true);
			this.collectFoodDrops = new CollectDropsNode(14.0, "food", 1.15, 100L);
			this.deliverStep = new SequenceNode(List.of(
					new ReturnToOwnerNode(2.8, 1.15, 500L),
					DepositOrOfferItemsNode.localized(
							() -> initialBagSnapshot, "food",
							"message.soulmate.task.find_food.done_items",
							"message.soulmate.task.find_food.done")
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
			if (returningAfterFailedExplore) {
				BtStatus ret = returnOnFailStep.tick(ctx);
				if (ret == BtStatus.RUNNING) {
					return BtStatus.RUNNING;
				}
				returnOnFailStep.onStop(ctx);
				returningAfterFailedExplore = false;
				view.social().notifyOwnerLocalized(
						"message.soulmate.explore_not_found", explorer.effectiveRadiusUsed(), "food");
				view.orders().failActiveTask("");
				return BtStatus.FAILURE;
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
			if (gained >= targetCount || (!explorer.isActive() && now - startedAtGameTime >= MAX_TASK_TICKS)) {
				if (gained > 0) {
					delivering = true;
					return deliverStep.tick(ctx);
				}
				view.social().notifyOwnerLocalized("message.soulmate.task.find_food.none_found");
				view.orders().failActiveTask("");
				return BtStatus.FAILURE;
			}

			if (activeTarget == null) {
				if (explorer.isActive()) {
					FrontierExploreHelper.StepOutcome outcome = explorer.tick(ctx);
					if (outcome == FrontierExploreHelper.StepOutcome.EXPLORING) {
						return BtStatus.RUNNING;
					}
					if (outcome == FrontierExploreHelper.StepOutcome.EXHAUSTED) {
						if (gained > 0) {
							delivering = true;
							return deliverStep.tick(ctx);
						}
						returningAfterFailedExplore = true;
						return BtStatus.RUNNING;
					}
					// READY_TO_RESCAN: probe local area for food immediately
					Optional<FoodTarget> foundDuringExplore = view.findSafeFoodTarget(SEARCH_RADIUS);
					if (foundDuringExplore.isEmpty()) {
						return BtStatus.RUNNING;
					}
					explorer.onTargetFound(ctx);
					activeTarget = foundDuringExplore.get();
					targetLiveTracked = activeTarget.kind() == FoodTarget.Kind.WILD_ANIMAL
							&& view.findLivingEntityPos(activeTarget.entityId()).isPresent();
					ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, activeTarget.pos());
				} else {
					Optional<FoodTarget> found = view.findSafeFoodTarget(SEARCH_RADIUS);
					if (found.isEmpty()) {
						if (explorer.tryStart(view, now, "food", false)) {
							return BtStatus.RUNNING;
						}
						if (gained > 0) {
							delivering = true;
							return deliverStep.tick(ctx);
						}
						if (explorer.effectiveRadiusUsed() > 0) {
							returningAfterFailedExplore = true;
							return BtStatus.RUNNING;
						}
						view.social().notifyOwnerLocalized("message.soulmate.task.find_food.none_found");
						view.orders().failActiveTask("");
						return BtStatus.FAILURE;
					}
					activeTarget = found.get();
					targetLiveTracked = activeTarget.kind() == FoodTarget.Kind.WILD_ANIMAL
							&& view.findLivingEntityPos(activeTarget.entityId()).isPresent();
					ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, activeTarget.pos());
				}
			} else if (activeTarget.kind() == FoodTarget.Kind.WILD_ANIMAL && targetLiveTracked) {
				// Continuously track moving animals instead of walking to their stale starting block!
				Optional<BlockPos3i> livePos = view.findLivingEntityPos(activeTarget.entityId());
				if (livePos.isEmpty()) {
					// Animal already died (e.g., from our previous hit) — collect its dropped meat promptly
					moveToTarget.onStop(ctx);
					ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
					activeTarget = null;
					targetLiveTracked = false;
					collectingDrops = true;
					return BtStatus.RUNNING;
				}
				activeTarget = new FoodTarget(FoodTarget.Kind.WILD_ANIMAL, livePos.get(), activeTarget.entityId());
				ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, livePos.get());
			}

			// Ranged bow/crossbow hunting when lacking any melee weapon: shoot as soon as within 12.5 blocks with LOS
			if (activeTarget.kind() == FoodTarget.Kind.WILD_ANIMAL && view.bag().preferRangedHunting()) {
				double distSq = activeTarget.pos().distanceSqTo(view.body().x(), view.body().eyeY(), view.body().z());
				if (distSq <= 12.5 * 12.5
						&& view.world().hasLineOfSightToBlock(
								activeTarget.pos().x(), activeTarget.pos().y(), activeTarget.pos().z(), true)) {
					if (view.world().huntWildFoodTarget(activeTarget.entityId())) {
						lastHuntStrikeTick = now;
					}
					Optional<BlockPos3i> stillAlive = targetLiveTracked
							? view.findLivingEntityPos(activeTarget.entityId())
							: Optional.empty();
					if (stillAlive.isEmpty()) {
						ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
						activeTarget = null;
						targetLiveTracked = false;
						collectingDrops = true;
					} else {
						activeTarget = new FoodTarget(FoodTarget.Kind.WILD_ANIMAL, stillAlive.get(), activeTarget.entityId());
						ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, stillAlive.get());
					}
					return BtStatus.RUNNING;
				}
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
					case DROPPED_ITEM -> {
						view.pickupNearbyItems(1.8);
						ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
						activeTarget = null;
					}
					case RIPE_CROP -> {
						view.harvestRipeCropAndReplant(
								activeTarget.pos().x(), activeTarget.pos().y(), activeTarget.pos().z());
						ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
						activeTarget = null;
						collectingDrops = true;
					}
					case WILD_ANIMAL -> {
						if (lastHuntStrikeTick == Long.MIN_VALUE || now - lastHuntStrikeTick >= HUNT_ATTACK_COOLDOWN_TICKS) {
							if (view.huntWildFoodTarget(activeTarget.entityId())) {
								lastHuntStrikeTick = now;
							}
						}
						// Stay locked onto the wounded animal until it actually drops meat instead of stopping early
						Optional<BlockPos3i> stillAlive = targetLiveTracked
								? view.findLivingEntityPos(activeTarget.entityId())
								: Optional.empty();
						if (stillAlive.isEmpty()) {
							ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
							activeTarget = null;
							targetLiveTracked = false;
							collectingDrops = true;
						} else {
							activeTarget = new FoodTarget(FoodTarget.Kind.WILD_ANIMAL, stillAlive.get(), activeTarget.entityId());
							ctx.blackboard().set(CompanionMemoryKeys.TASK_TARGET_POS, stillAlive.get());
						}
					}
				}
			} else {
				consecutiveFailures++;
				if (activeTarget != null) {
					view.mind().spatialMemory().blacklistPos(activeTarget.pos(), 220L, now);
				}
				ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
				activeTarget = null;
				if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
					if (gained > 0) {
						delivering = true;
						return deliverStep.tick(ctx);
					}
					view.social().notifyOwnerLocalized("message.soulmate.task.find_food.unreachable");
					view.orders().failActiveTask("");
					return BtStatus.FAILURE;
				}
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onPause(BtContext ctx) {
			// Suspend active locomotion while preserving startingEdibleCount, initialBagSnapshot, delivery & explore route
			moveToTarget.onStop(ctx);
			moveToDrop.onStop(ctx);
			collectFoodDrops.onStop(ctx);
			deliverStep.onStop(ctx);
			returnOnFailStep.onStop(ctx);
			explorer.onPause(ctx);
			ctx.companion().motor().stop();
		}

		@Override
		public void onStop(BtContext ctx) {
			moveToTarget.onStop(ctx);
			moveToDrop.onStop(ctx);
			collectFoodDrops.onStop(ctx);
			deliverStep.onStop(ctx);
			returnOnFailStep.onStop(ctx);
			explorer.reset(ctx);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_TARGET_POS);
			ctx.blackboard().remove(CompanionMemoryKeys.TASK_PROGRESS_COUNT);
			activeTarget = null;
			targetLiveTracked = false;
			initialBagSnapshot = null;
			startingEdibleCount = -1;
			startedAtGameTime = Long.MIN_VALUE;
			lastHuntStrikeTick = Long.MIN_VALUE;
			consecutiveFailures = 0;
			collectingDrops = false;
			delivering = false;
			returningAfterFailedExplore = false;
		}
	}
}
