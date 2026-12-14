package com.soulmate.api;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.api.tactical.TacticalPlan;
import com.soulmate.api.view.BagControl;
import com.soulmate.api.view.BodyControl;
import com.soulmate.api.view.MindControl;
import com.soulmate.api.view.MotorControl;
import com.soulmate.api.view.OrderControl;
import com.soulmate.api.view.SocialControl;
import com.soulmate.api.view.WorldControl;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Public, engine-decoupled view and high-level control surface for a SoulMate companion (API v1.0).
 * Exposed to {@code com.soulmate.api.*} so external addons and BT nodes never depend on internal entity classes.
 * <p>
 * Domain controls are organized into zero-allocation sub-views:
 * {@link #body()}, {@link #motor()}, {@link #world()}, {@link #bag()}, {@link #social()},
 * {@link #mind()}, {@link #orders()}, and {@link #skills()}.
 */
public interface CompanionView {
	UUID companionUuid();

	UUID ownerUuid();

	int generationId();

	double x();

	double y();

	double eyeY();

	double z();

	int blockX();

	int blockY();

	int blockZ();

	float health();

	float maxHealth();

	boolean isInImmediateDanger();

	default boolean isInWater() {
		return false;
	}

	default boolean isOwnerInWater() {
		return false;
	}

	default boolean isOwnerRunning() {
		return false;
	}

	boolean escapeDanger();

	// World & block-breaking actions (delta-time driven by BT leaves)
	boolean equipBestToolFor(int x, int y, int z);

	boolean canHarvestBlock(int x, int y, int z);

	float destroyProgressPerTick(int x, int y, int z);

	void showBreakStage(int x, int y, int z, int stage);

	boolean breakBlockWithDrops(int x, int y, int z);

	boolean isBlockAirOrReplaceable(int x, int y, int z);

	boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves);

	// Budgeted scanning & safe food discovery
	Optional<BlockPos3i> stepScanNaturalLog(BudgetedScanCursor cursor, int budget);

	Optional<BlockPos3i> findAdjacentNaturalLog(BlockPos3i origin);

	Optional<BlockPos3i> stepScanTargetBlock(BudgetedScanCursor cursor, String blockOrTagSpec, int budget);

	Optional<BlockPos3i> findAdjacentTargetBlock(BlockPos3i origin, String blockOrTagSpec);

	Optional<FoodTarget> findSafeFoodTarget(double radius);

	boolean harvestRipeCropAndReplant(int x, int y, int z);

	boolean huntWildFoodTarget(int entityId);

	default Optional<BlockPos3i> findLivingEntityPos(int entityId) {
		return Optional.empty();
	}

	// Inventory snapshots & matching transfers
	int pickupNearbyItems(double radius);

	int offerCollectedItemsToOwner(int maxStacks);

	Map<String, Integer> snapshotInventoryCounts();

	int offerGainedItemsToOwner(Map<String, Integer> beforeCounts, String optionalItemSpec);

	int inventoryItemCount();

	int edibleItemCount();

	int countMatchingItems(String itemOrTagSpec);

	int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount);

	// Tactical mini-brain & scaffolding support
	default int countPlaceableBlocks() {
		return 0;
	}

	default boolean isStandingOnOwnScaffold() {
		return false;
	}

	default Optional<BlockPos3i> findSafeScaffoldSourceBlock(int radius) {
		return Optional.empty();
	}

	default Optional<TacticalPlan> consultTacticalAdvisors(BlockPos3i goalTarget) {
		return Optional.empty();
	}

	default List<BlockPos3i> collectConnectedTreeLogs(BlockPos3i origin, int maxLogs) {
		return origin != null ? List.of(origin) : List.of();
	}

	default Optional<BlockPos3i> findNearestCollectibleDrop(
			double radius, String optionalItemSpec, Set<BlockPos3i> excluded) {
		return Optional.empty();
	}

	// Proactive reflex perception & brain telemetry
	default boolean isOnFire() {
		return false;
	}

	default Optional<BlockPos3i> findNearestWaterPos(int radius) {
		return Optional.empty();
	}

	default boolean isBlockingOwnerBuildAim() {
		return false;
	}

	default Optional<BlockPos3i> findSafeSidestepPos() {
		return Optional.empty();
	}

	default boolean isEnclosedInPitOrBox() {
		return false;
	}

	default void recordTacticalNote(String note) {
	}

	default WorldSituation sampleWorldSituation() {
		return WorldSituation.EMPTY;
	}

	// === Zero-allocation domain sub-views (API v1.0) ===

	default BodyControl body() {
		return BodyControl.NOOP;
	}

	default MotorControl motor() {
		return MotorControl.NOOP;
	}

	default WorldControl world() {
		return WorldControl.NOOP;
	}

	default BagControl bag() {
		return BagControl.NOOP;
	}

	default SocialControl social() {
		return SocialControl.NOOP;
	}

	default MindControl mind() {
		return MindControl.NOOP;
	}

	default OrderControl orders() {
		return OrderControl.NOOP;
	}

	default SkillModifierQuery skills() {
		return SkillModifierQuery.IDENTITY;
	}
}
