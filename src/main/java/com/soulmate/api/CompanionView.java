package com.soulmate.api;

import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.tactical.TacticalPlan;
import com.soulmate.api.task.TaskInstance;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Public, engine-decoupled view and high-level control surface for a SoulMate companion.
 * Exposed to {@code com.soulmate.api.*} so external addons and BT nodes never depend on internal entity classes.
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

	boolean escapeDanger();

	boolean tryEatFood();

	boolean isOwnerOnline();

	boolean isOwnerInSameDimension();

	double ownerX();

	double ownerY();

	double ownerZ();

	double ownerEyeY();

	double distanceToOwnerSq();

	boolean navigateToOwner(double speedModifier);

	PathStepStatus stepAStarToBlock(
			int x,
			int y,
			int z,
			double reachDistance,
			double speedModifier,
			boolean requireLineOfSight,
			boolean allowThroughLeaves,
			boolean allowModifyTerrain);

	void stopNavigation();

	boolean isNavigating();

	void lookAt(double x, double y, double z);

	/**
	 * Kernel "Look-Before-Act" gate for block breaking, placing, and interaction.
	 * Locks high-priority gaze &amp; body turn onto {@code (x, y, z)} and returns {@code true}
	 * once the companion is facing the target so it never acts behind its back.
	 */
	default boolean focusWorldAction(double x, double y, double z) {
		lookAt(x, y, z);
		return true;
	}

	void swingHand();

	boolean teleportNearOwner();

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

	// Inventory, tasks, voice & owner communication
	int pickupNearbyItems(double radius);

	int offerCollectedItemsToOwner(int maxStacks);

	Map<String, Integer> snapshotInventoryCounts();

	int offerGainedItemsToOwner(Map<String, Integer> beforeCounts, String optionalItemSpec);

	int inventoryItemCount();

	int edibleItemCount();

	int countMatchingItems(String itemOrTagSpec);

	int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount);

	boolean assistOwnerAgainstHostiles(double radius);

	Optional<TaskInstance> activeTask();

	boolean enqueueOrder(Identifier taskId, Map<String, String> params);

	void completeActiveTask(String summary);

	void failActiveTask(String reason);

	Optional<ActiveRequest> activeRequest();

	void completeActiveRequest(String summary);

	void failActiveRequest(String reason);

	void notifyOwner(String message);

	void playVoice(VoiceEvent event);

	// Tactical mini-brain & scaffolding support (defaults keep unit-test mocks lightweight)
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

	// Proactive reflex perception & brain telemetry (defaults keep unit-test mocks lightweight)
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
}
