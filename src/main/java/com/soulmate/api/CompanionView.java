package com.soulmate.api;

import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.task.TaskInstance;

import java.util.Optional;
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

	double z();

	int blockX();

	int blockY();

	int blockZ();

	float health();

	float maxHealth();

	boolean isInImmediateDanger();

	boolean escapeDanger();

	boolean tryEatFood();

	boolean isOwnerOnline();

	boolean isOwnerInSameDimension();

	double ownerX();

	double ownerY();

	double ownerZ();

	double ownerEyeY();

	double distanceToOwnerSq();

	void navigateTo(double x, double y, double z, double speedModifier);

	boolean navigateToOwner(double speedModifier);

	void stopNavigation();

	boolean isNavigating();

	void lookAt(double x, double y, double z);

	void swingHand();

	boolean teleportNearOwner();

	// World & block-breaking actions (delta-time driven by BT leaves)
	boolean equipBestToolFor(int x, int y, int z);

	boolean canHarvestBlock(int x, int y, int z);

	float destroyProgressPerTick(int x, int y, int z);

	void showBreakStage(int x, int y, int z, int stage);

	boolean breakBlockWithDrops(int x, int y, int z);

	boolean isBlockAirOrReplaceable(int x, int y, int z);

	// Budgeted scanning & safe food discovery
	Optional<BlockPos3i> stepScanNaturalLog(BudgetedScanCursor cursor, int budget);

	Optional<BlockPos3i> stepScanTargetBlock(BudgetedScanCursor cursor, String blockOrTagSpec, int budget);

	Optional<FoodTarget> findSafeFoodTarget(double radius);

	boolean harvestRipeCropAndReplant(int x, int y, int z);

	boolean huntWildFoodTarget(int entityId);

	// Inventory, tasks, voice & owner communication
	int pickupNearbyItems(double radius);

	int offerCollectedItemsToOwner(int maxStacks);

	int inventoryItemCount();

	int edibleItemCount();

	Optional<TaskInstance> activeTask();

	void completeActiveTask(String summary);

	void failActiveTask(String reason);

	void notifyOwner(String message);

	void playVoice(VoiceEvent event);
}
