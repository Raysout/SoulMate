package com.soulmate.testutil;

import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.view.BagControl;
import com.soulmate.api.view.BodyControl;
import com.soulmate.api.view.MotorControl;
import com.soulmate.api.view.OrderControl;
import com.soulmate.api.view.SocialControl;
import com.soulmate.api.view.WorldControl;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Reusable test base stub implementing {@link CompanionView} and routing all domain sub-views
 * ({@code body/motor/world/bag/social/orders}) to overridable hook methods for lightweight JUnit tests.
 */
public abstract class BaseStubCompanionView implements CompanionView {
	private final BodyControl bodyControl = new BodyControl() {
		@Override public double x() { return BaseStubCompanionView.this.x(); }
		@Override public double y() { return BaseStubCompanionView.this.y(); }
		@Override public double eyeY() { return BaseStubCompanionView.this.eyeY(); }
		@Override public double z() { return BaseStubCompanionView.this.z(); }
		@Override public int blockX() { return BaseStubCompanionView.this.blockX(); }
		@Override public int blockY() { return BaseStubCompanionView.this.blockY(); }
		@Override public int blockZ() { return BaseStubCompanionView.this.blockZ(); }
		@Override public float health() { return BaseStubCompanionView.this.health(); }
		@Override public float maxHealth() { return BaseStubCompanionView.this.maxHealth(); }
		@Override public boolean isInWater() { return BaseStubCompanionView.this.isInWater(); }
		@Override public void lookAt(double x, double y, double z) { BaseStubCompanionView.this.lookAt(x, y, z); }
		@Override public boolean focusWorldAction(double x, double y, double z) { return BaseStubCompanionView.this.focusWorldAction(x, y, z); }
		@Override public void swingHand() { BaseStubCompanionView.this.swingHand(); }
	};

	private final MotorControl motorControl = new MotorControl() {
		@Override public boolean navigateToOwner(double speedModifier) { return BaseStubCompanionView.this.navigateToOwner(speedModifier); }
		@Override public PathStepStatus stepToBlock(
				int x, int y, int z, double reachDistance, double speedModifier,
				boolean requireLineOfSight, boolean allowThroughLeaves, boolean allowModifyTerrain) {
			return BaseStubCompanionView.this.stepAStarToBlock(
					x, y, z, reachDistance, speedModifier, requireLineOfSight, allowThroughLeaves, allowModifyTerrain);
		}
		@Override public void stop() { BaseStubCompanionView.this.stopNavigation(); }
		@Override public boolean isNavigating() { return BaseStubCompanionView.this.isNavigating(); }
		@Override public boolean teleportNearOwner() { return BaseStubCompanionView.this.teleportNearOwner(); }
	};

	private final WorldControl worldControl = new WorldControl() {
		@Override public boolean canHarvestBlock(int x, int y, int z) { return BaseStubCompanionView.this.canHarvestBlock(x, y, z); }
		@Override public float destroyProgressPerTick(int x, int y, int z) { return BaseStubCompanionView.this.destroyProgressPerTick(x, y, z); }
		@Override public void showBreakStage(int x, int y, int z, int stage) { BaseStubCompanionView.this.showBreakStage(x, y, z, stage); }
		@Override public boolean breakBlockWithDrops(int x, int y, int z) { return BaseStubCompanionView.this.breakBlockWithDrops(x, y, z); }
		@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return BaseStubCompanionView.this.isBlockAirOrReplaceable(x, y, z); }
		@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) {
			return BaseStubCompanionView.this.hasLineOfSightToBlock(x, y, z, allowThroughLeaves);
		}
		@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return BaseStubCompanionView.this.harvestRipeCropAndReplant(x, y, z); }
		@Override public boolean huntWildFoodTarget(int entityId) { return BaseStubCompanionView.this.huntWildFoodTarget(entityId); }
	};

	private final BagControl bagControl = new BagControl() {
		@Override public boolean equipBestToolFor(int x, int y, int z) { return BaseStubCompanionView.this.equipBestToolFor(x, y, z); }
		@Override public int pickupNearbyItems(double radius) { return BaseStubCompanionView.this.pickupNearbyItems(radius); }
		@Override public int offerCollectedItemsToOwner(int maxStacks) { return BaseStubCompanionView.this.offerCollectedItemsToOwner(maxStacks); }
		@Override public int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount) {
			return BaseStubCompanionView.this.transferMatchingItemsToOwner(itemOrTagSpec, maxCount);
		}
		@Override public int itemCount() { return BaseStubCompanionView.this.inventoryItemCount(); }
		@Override public int edibleCount() { return BaseStubCompanionView.this.edibleItemCount(); }
		@Override public int placeableBlockCount() { return BaseStubCompanionView.this.countPlaceableBlocks(); }
		@Override public boolean tryEatFood() { return BaseStubCompanionView.this.tryEatFood(); }
	};

	private final SocialControl socialControl = new SocialControl() {
		@Override public boolean isOwnerOnline() { return BaseStubCompanionView.this.isOwnerOnline(); }
		@Override public boolean isOwnerInSameDimension() { return BaseStubCompanionView.this.isOwnerInSameDimension(); }
		@Override public boolean isOwnerInWater() { return BaseStubCompanionView.this.isOwnerInWater(); }
		@Override public double ownerX() { return BaseStubCompanionView.this.ownerX(); }
		@Override public double ownerY() { return BaseStubCompanionView.this.ownerY(); }
		@Override public double ownerZ() { return BaseStubCompanionView.this.ownerZ(); }
		@Override public double ownerEyeY() { return BaseStubCompanionView.this.ownerEyeY(); }
		@Override public double distanceToOwnerSq() { return BaseStubCompanionView.this.distanceToOwnerSq(); }
		@Override public void notifyOwner(String message) { BaseStubCompanionView.this.notifyOwner(message); }
		@Override public void notifyOwnerLocalized(String translationKey, Object... args) {
			BaseStubCompanionView.this.notifyOwnerLocalized(translationKey, args);
		}
		@Override public void playVoice(VoiceEvent event) { BaseStubCompanionView.this.playVoice(event); }
		@Override public boolean assistOwnerAgainstHostiles(double radius) { return BaseStubCompanionView.this.assistOwnerAgainstHostiles(radius); }
	};

	private final OrderControl orderControl = new OrderControl() {
		@Override public Optional<TaskInstance> activeTask() { return BaseStubCompanionView.this.activeTask(); }
		@Override public boolean enqueueOrder(Identifier taskId, Map<String, String> params) {
			return BaseStubCompanionView.this.enqueueOrder(taskId, params);
		}
		@Override public void completeActiveTask(String summary) { BaseStubCompanionView.this.completeActiveTask(summary); }
		@Override public void failActiveTask(String reason) { BaseStubCompanionView.this.failActiveTask(reason); }
		@Override public Optional<ActiveRequest> activeRequest() { return BaseStubCompanionView.this.activeRequest(); }
		@Override public void completeActiveRequest(String summary) { BaseStubCompanionView.this.completeActiveRequest(summary); }
		@Override public void failActiveRequest(String reason) { BaseStubCompanionView.this.failActiveRequest(reason); }
	};

	@Override public BodyControl body() { return bodyControl; }
	@Override public MotorControl motor() { return motorControl; }
	@Override public WorldControl world() { return worldControl; }
	@Override public BagControl bag() { return bagControl; }
	@Override public SocialControl social() { return socialControl; }
	@Override public OrderControl orders() { return orderControl; }

	@Override public UUID companionUuid() { return UUID.randomUUID(); }
	@Override public UUID ownerUuid() { return UUID.randomUUID(); }
	@Override public int generationId() { return 1; }
	@Override public double x() { return 0; }
	@Override public double y() { return 64; }
	@Override public double eyeY() { return y() + 1.62; }
	@Override public double z() { return 0; }
	@Override public int blockX() { return (int) Math.floor(x()); }
	@Override public int blockY() { return (int) Math.floor(y()); }
	@Override public int blockZ() { return (int) Math.floor(z()); }
	@Override public float health() { return 20f; }
	@Override public float maxHealth() { return 20f; }
	@Override public boolean isInImmediateDanger() { return false; }
	@Override public boolean escapeDanger() { return false; }
	@Override public boolean equipBestToolFor(int x, int y, int z) { return false; }
	@Override public boolean canHarvestBlock(int x, int y, int z) { return true; }
	@Override public float destroyProgressPerTick(int x, int y, int z) { return 0.5f; }
	@Override public void showBreakStage(int x, int y, int z, int stage) {}
	@Override public boolean breakBlockWithDrops(int x, int y, int z) { return true; }
	@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return false; }
	@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) { return true; }
	@Override public Optional<BlockPos3i> stepScanNaturalLog(BudgetedScanCursor cursor, int budget) { return Optional.empty(); }
	@Override public Optional<BlockPos3i> findAdjacentNaturalLog(BlockPos3i origin) { return Optional.empty(); }
	@Override public Optional<BlockPos3i> stepScanTargetBlock(BudgetedScanCursor cursor, String spec, int budget) { return Optional.empty(); }
	@Override public Optional<BlockPos3i> findAdjacentTargetBlock(BlockPos3i origin, String spec) { return Optional.empty(); }
	@Override public Optional<FoodTarget> findSafeFoodTarget(double radius) { return Optional.empty(); }
	@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return false; }
	@Override public boolean huntWildFoodTarget(int entityId) { return false; }
	@Override public int pickupNearbyItems(double radius) { return 0; }
	@Override public int offerCollectedItemsToOwner(int maxStacks) { return 0; }
	@Override public Map<String, Integer> snapshotInventoryCounts() { return Map.of(); }
	@Override public int offerGainedItemsToOwner(Map<String, Integer> beforeCounts, String optionalItemSpec) { return 0; }
	@Override public int inventoryItemCount() { return 0; }
	@Override public int edibleItemCount() { return 0; }
	@Override public int countMatchingItems(String itemOrTagSpec) { return 0; }
	@Override public int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount) { return 0; }

	// Hook methods for test subclasses
	public boolean tryEatFood() { return false; }
	public boolean isOwnerOnline() { return true; }
	public boolean isOwnerInSameDimension() { return true; }
	public double ownerX() { return 0; }
	public double ownerY() { return 64; }
	public double ownerZ() { return 0; }
	public double ownerEyeY() { return ownerY() + 1.62; }
	public double distanceToOwnerSq() {
		double dx = ownerX() - x(), dy = ownerY() - y(), dz = ownerZ() - z();
		return dx * dx + dy * dy + dz * dz;
	}
	public boolean navigateToOwner(double speed) { return true; }
	public PathStepStatus stepAStarToBlock(int x, int y, int z, double reach, double speed, boolean los, boolean leaves, boolean modify) {
		return PathStepStatus.ARRIVED;
	}
	public void stopNavigation() {}
	public boolean isNavigating() { return false; }
	public void lookAt(double x, double y, double z) {}
	public boolean focusWorldAction(double x, double y, double z) { lookAt(x, y, z); return true; }
	public void swingHand() {}
	public boolean teleportNearOwner() { return true; }
	public boolean assistOwnerAgainstHostiles(double radius) { return false; }
	public Optional<TaskInstance> activeTask() { return Optional.empty(); }
	public boolean enqueueOrder(Identifier taskId, Map<String, String> params) { return false; }
	public void completeActiveTask(String summary) {}
	public void failActiveTask(String reason) {}
	public Optional<ActiveRequest> activeRequest() { return Optional.empty(); }
	public void completeActiveRequest(String summary) {}
	public void failActiveRequest(String reason) {}
	public void notifyOwner(String message) {}
	public void notifyOwnerLocalized(String translationKey, Object... args) { notifyOwner(translationKey); }
	public void playVoice(VoiceEvent event) {}
}
