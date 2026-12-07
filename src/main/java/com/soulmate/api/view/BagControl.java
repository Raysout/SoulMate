package com.soulmate.api.view;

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

	default boolean tryAcquireHarvestToolFromBaseChest(int targetX, int targetY, int targetZ) {
		return false;
	}
}
