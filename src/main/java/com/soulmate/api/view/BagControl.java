package com.soulmate.api.view;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Optional;

/**
 * Inventory, equipment, pickup, and self-care controls for a companion.
 */
public interface BagControl {
	boolean equipBestToolFor(int x, int y, int z);

	int pickupNearbyItems(double radius);

	int offerCollectedItemsToOwner(int maxStacks);

	int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount);

	int itemCount();

	int edibleCount();

	int placeableBlockCount();

	boolean tryEatFood();

	default boolean equipBestArmor() {
		return false;
	}

	/**
	 * Locates a remembered base chest or nearby container holding a harvest tool for {@code (targetX, targetY, targetZ)}
	 * without transferring any items yet so the companion can physically walk there first.
	 */
	default Optional<BlockPos3i> findChestWithHarvestTool(int targetX, int targetY, int targetZ) {
		return Optional.empty();
	}

	/**
	 * Physically opens {@code (chestX, chestY, chestZ)} (requires standing within physical reach) and borrows
	 * the best harvest tool for {@code (targetX, targetY, targetZ)}.
	 */
	default boolean takeHarvestToolFromChest(int chestX, int chestY, int chestZ, int targetX, int targetY, int targetZ) {
		return false;
	}

	/**
	 * @deprecated Use physical two-step {@link #findChestWithHarvestTool} + walk + {@link #takeHarvestToolFromChest}.
	 */
	@Deprecated
	default boolean tryAcquireHarvestToolFromBaseChest(int targetX, int targetY, int targetZ) {
		return false;
	}
}
