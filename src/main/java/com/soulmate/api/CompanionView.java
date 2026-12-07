package com.soulmate.api;

import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.tactical.TacticalPlan;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.view.BagControl;
import com.soulmate.api.view.BodyControl;
import com.soulmate.api.view.MindControl;
import com.soulmate.api.view.MotorControl;
import com.soulmate.api.view.OrderControl;
import com.soulmate.api.view.SocialControl;
import com.soulmate.api.view.WorldControl;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Public, engine-decoupled view and high-level control surface for a SoulMate companion.
 * Exposed to {@code com.soulmate.api.*} so external addons and BT nodes never depend on internal entity classes.
 * <p>
 * <b>Canonical API surface:</b> new impulses, mechanics, tasks, and addons should prefer the domain sub-views
 * ({@link #body()}, {@link #motor()}, {@link #world()}, {@link #bag()}, {@link #social()}, {@link #mind()},
 * {@link #orders()}). Flat legacy methods with direct sub-view equivalents are marked {@code @Deprecated} for gradual migration.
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

	/** @deprecated Prefer {@link #bag()}{@code .tryEatFood()}. */
	@Deprecated
	boolean tryEatFood();

	/** @deprecated Prefer {@link #social()}{@code .isOwnerOnline()}. */
	@Deprecated
	boolean isOwnerOnline();

	/** @deprecated Prefer {@link #social()}{@code .isOwnerInSameDimension()}. */
	@Deprecated
	boolean isOwnerInSameDimension();

	/** @deprecated Prefer {@link #social()}{@code .ownerX()}. */
	@Deprecated
	double ownerX();

	/** @deprecated Prefer {@link #social()}{@code .ownerY()}. */
	@Deprecated
	double ownerY();

	/** @deprecated Prefer {@link #social()}{@code .ownerZ()}. */
	@Deprecated
	double ownerZ();

	/** @deprecated Prefer {@link #social()}{@code .ownerEyeY()}. */
	@Deprecated
	double ownerEyeY();

	/** @deprecated Prefer {@link #social()}{@code .distanceToOwnerSq()}. */
	@Deprecated
	double distanceToOwnerSq();

	/** @deprecated Prefer {@link #motor()}{@code .navigateToOwner(double)}. */
	@Deprecated
	boolean navigateToOwner(double speedModifier);

	/** @deprecated Prefer {@link #motor()}{@code .stepToBlock(...)}. */
	@Deprecated
	PathStepStatus stepAStarToBlock(
			int x,
			int y,
			int z,
			double reachDistance,
			double speedModifier,
			boolean requireLineOfSight,
			boolean allowThroughLeaves,
			boolean allowModifyTerrain);

	/** @deprecated Prefer {@link #motor()}{@code .stop()}. */
	@Deprecated
	void stopNavigation();

	/** @deprecated Prefer {@link #motor()}{@code .isNavigating()}. */
	@Deprecated
	boolean isNavigating();

	/** @deprecated Prefer {@link #body()}{@code .lookAt(double, double, double)}. */
	@Deprecated
	void lookAt(double x, double y, double z);

	/**
	 * Kernel "Look-Before-Act" gate for block breaking, placing, and interaction.
	 * Locks high-priority gaze &amp; body turn onto {@code (x, y, z)} and returns {@code true}
	 * once the companion is facing the target so it never acts behind its back.
	 *
	 * @deprecated Prefer {@link #body()}{@code .focusWorldAction(double, double, double)}.
	 */
	@Deprecated
	default boolean focusWorldAction(double x, double y, double z) {
		lookAt(x, y, z);
		return true;
	}

	/** @deprecated Prefer {@link #body()}{@code .swingHand()}. */
	@Deprecated
	void swingHand();

	/** @deprecated Prefer {@link #motor()}{@code .teleportNearOwner()}. */
	@Deprecated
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

	/**
	 * Returns the live block position of an alive entity by ID, or empty if dead/gone.
	 */
	default Optional<BlockPos3i> findLivingEntityPos(int entityId) {
		return Optional.empty();
	}

	// Inventory, tasks, voice & owner communication
	int pickupNearbyItems(double radius);

	int offerCollectedItemsToOwner(int maxStacks);

	Map<String, Integer> snapshotInventoryCounts();

	int offerGainedItemsToOwner(Map<String, Integer> beforeCounts, String optionalItemSpec);

	int inventoryItemCount();

	int edibleItemCount();

	int countMatchingItems(String itemOrTagSpec);

	int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount);

	/** @deprecated Prefer {@link #social()}{@code .assistOwnerAgainstHostiles(double)}. */
	@Deprecated
	boolean assistOwnerAgainstHostiles(double radius);

	/** @deprecated Prefer {@link #orders()}{@code .activeTask()}. */
	@Deprecated
	Optional<TaskInstance> activeTask();

	/** @deprecated Prefer {@link #orders()}{@code .enqueueOrder(Identifier, Map)}. */
	@Deprecated
	boolean enqueueOrder(Identifier taskId, Map<String, String> params);

	/** @deprecated Prefer {@link #orders()}{@code .completeActiveTask(String)}. */
	@Deprecated
	void completeActiveTask(String summary);

	/** @deprecated Prefer {@link #orders()}{@code .failActiveTask(String)}. */
	@Deprecated
	void failActiveTask(String reason);

	/** @deprecated Prefer {@link #orders()}{@code .activeRequest()}. */
	@Deprecated
	Optional<ActiveRequest> activeRequest();

	/** @deprecated Prefer {@link #orders()}{@code .completeActiveRequest(String)}. */
	@Deprecated
	void completeActiveRequest(String summary);

	/** @deprecated Prefer {@link #orders()}{@code .failActiveRequest(String)}. */
	@Deprecated
	void failActiveRequest(String reason);

	/** @deprecated Prefer {@link #social()}{@code .notifyOwner(String)}. */
	@Deprecated
	void notifyOwner(String message);

	/** @deprecated Prefer {@link #social()}{@code .notifyOwnerLocalized(String, Object...)}. */
	@Deprecated
	default void notifyOwnerLocalized(String translationKey, Object... args) {
		notifyOwner(translationKey);
	}

	/** @deprecated Prefer {@link #social()}{@code .playVoice(VoiceEvent)}. */
	@Deprecated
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

	/**
	 * Captures a fresh {@link WorldSituation} snapshot from the live world for {@code SituationSensor}.
	 */
	default WorldSituation sampleWorldSituation() {
		return WorldSituation.EMPTY;
	}

	// Clean domain sub-views (preferred entry points for new impulses, tasks, and addons)
	@SuppressWarnings("deprecation")
	default BodyControl body() {
		CompanionView self = this;
		return new BodyControl() {
			@Override public double x() { return self.x(); }
			@Override public double y() { return self.y(); }
			@Override public double eyeY() { return self.eyeY(); }
			@Override public double z() { return self.z(); }
			@Override public int blockX() { return self.blockX(); }
			@Override public int blockY() { return self.blockY(); }
			@Override public int blockZ() { return self.blockZ(); }
			@Override public float health() { return self.health(); }
			@Override public float maxHealth() { return self.maxHealth(); }
			@Override public boolean isInWater() { return self.isInWater(); }
			@Override public void lookAt(double x, double y, double z) { self.lookAt(x, y, z); }
			@Override public boolean focusWorldAction(double x, double y, double z) { return self.focusWorldAction(x, y, z); }
			@Override public void swingHand() { self.swingHand(); }
		};
	}

	@SuppressWarnings("deprecation")
	default MotorControl motor() {
		CompanionView self = this;
		return new MotorControl() {
			@Override public boolean navigateToOwner(double speedModifier) { return self.navigateToOwner(speedModifier); }
			@Override public PathStepStatus stepToBlock(
					int x, int y, int z, double reachDistance, double speedModifier,
					boolean requireLineOfSight, boolean allowThroughLeaves, boolean allowModifyTerrain) {
				return self.stepAStarToBlock(x, y, z, reachDistance, speedModifier,
						requireLineOfSight, allowThroughLeaves, allowModifyTerrain);
			}
			@Override public void stop() { self.stopNavigation(); }
			@Override public boolean isNavigating() { return self.isNavigating(); }
			@Override public boolean teleportNearOwner() { return self.teleportNearOwner(); }
		};
	}

	default WorldControl world() {
		CompanionView self = this;
		return new WorldControl() {
			@Override public boolean canHarvestBlock(int x, int y, int z) { return self.canHarvestBlock(x, y, z); }
			@Override public float destroyProgressPerTick(int x, int y, int z) { return self.destroyProgressPerTick(x, y, z); }
			@Override public void showBreakStage(int x, int y, int z, int stage) { self.showBreakStage(x, y, z, stage); }
			@Override public boolean breakBlockWithDrops(int x, int y, int z) { return self.breakBlockWithDrops(x, y, z); }
			@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return self.isBlockAirOrReplaceable(x, y, z); }
			@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) {
				return self.hasLineOfSightToBlock(x, y, z, allowThroughLeaves);
			}
			@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return self.harvestRipeCropAndReplant(x, y, z); }
			@Override public boolean huntWildFoodTarget(int entityId) { return self.huntWildFoodTarget(entityId); }
		};
	}

	@SuppressWarnings("deprecation")
	default BagControl bag() {
		CompanionView self = this;
		return new BagControl() {
			@Override public boolean equipBestToolFor(int x, int y, int z) { return self.equipBestToolFor(x, y, z); }
			@Override public int pickupNearbyItems(double radius) { return self.pickupNearbyItems(radius); }
			@Override public int offerCollectedItemsToOwner(int maxStacks) { return self.offerCollectedItemsToOwner(maxStacks); }
			@Override public int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount) {
				return self.transferMatchingItemsToOwner(itemOrTagSpec, maxCount);
			}
			@Override public int itemCount() { return self.inventoryItemCount(); }
			@Override public int edibleCount() { return self.edibleItemCount(); }
			@Override public int placeableBlockCount() { return self.countPlaceableBlocks(); }
			@Override public boolean tryEatFood() { return self.tryEatFood(); }
		};
	}

	@SuppressWarnings("deprecation")
	default SocialControl social() {
		CompanionView self = this;
		return new SocialControl() {
			@Override public boolean isOwnerOnline() { return self.isOwnerOnline(); }
			@Override public boolean isOwnerInSameDimension() { return self.isOwnerInSameDimension(); }
			@Override public boolean isOwnerInWater() { return self.isOwnerInWater(); }
			@Override public double ownerX() { return self.ownerX(); }
			@Override public double ownerY() { return self.ownerY(); }
			@Override public double ownerZ() { return self.ownerZ(); }
			@Override public double ownerEyeY() { return self.ownerEyeY(); }
			@Override public double distanceToOwnerSq() { return self.distanceToOwnerSq(); }
			@Override public void notifyOwner(String message) { self.notifyOwner(message); }
			@Override public void notifyOwnerLocalized(String translationKey, Object... args) {
				self.notifyOwnerLocalized(translationKey, args);
			}
			@Override public void playVoice(VoiceEvent event) { self.playVoice(event); }
			@Override public boolean assistOwnerAgainstHostiles(double radius) { return self.assistOwnerAgainstHostiles(radius); }
		};
	}

	default MindControl mind() {
		return MindControl.NOOP;
	}

	@SuppressWarnings("deprecation")
	default OrderControl orders() {
		CompanionView self = this;
		return new OrderControl() {
			@Override public Optional<TaskInstance> activeTask() { return self.activeTask(); }
			@Override public boolean enqueueOrder(Identifier taskId, Map<String, String> params) {
				return self.enqueueOrder(taskId, params);
			}
			@Override public void completeActiveTask(String summary) { self.completeActiveTask(summary); }
			@Override public void failActiveTask(String reason) { self.failActiveTask(reason); }
			@Override public Optional<ActiveRequest> activeRequest() { return self.activeRequest(); }
			@Override public void completeActiveRequest(String summary) { self.completeActiveRequest(summary); }
			@Override public void failActiveRequest(String reason) { self.failActiveRequest(reason); }
		};
	}
}
