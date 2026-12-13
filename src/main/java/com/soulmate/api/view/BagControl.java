package com.soulmate.api.view;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.ChestCategory;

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
	 * Returns {@code true} when the companion has no melee weapon (sword/axe) but carries a bow/crossbow + arrows,
	 * so tasks like hunting passive animals should engage from ranged distance instead of punching bare-handed.
	 */
	default boolean preferRangedHunting() {
		return false;
	}

	/**
	 * Number of non-empty backpack slots (out of 26). Used to trigger base-chest unloading when near full.
	 */
	default int occupiedSlotCount() {
		return 0;
	}

	/**
	 * Physically opens {@code (chestX, chestY, chestZ)} (requires standing within reach) and deposits surplus loot
	 * while preserving weapons, tools, armor, shields, bows/arrows, and self-care food/scaffold reserves.
	 *
	 * @return number of items moved into the chest
	 */
	default int depositSurplusToChest(int chestX, int chestY, int chestZ) {
		return 0;
	}

	/**
	 * Dominant thematic category among currently unloadable surplus items in the backpack
	 * so autonomous unloading picks the matching themed chest (e.g. ores chest, wood chest, food chest).
	 */
	default ChestCategory dominantSurplusCategory() {
		return ChestCategory.MISC;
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
	 * Borrows the best harvest tool from {@code (chestX, chestY, chestZ)} and returns its registry item ID
	 * so the task can return it to the same base chest once finished.
	 */
	default Optional<String> borrowHarvestToolFromChest(
			int chestX, int chestY, int chestZ, int targetX, int targetY, int targetZ) {
		return takeHarvestToolFromChest(chestX, chestY, chestZ, targetX, targetY, targetZ)
				? Optional.of("")
				: Optional.empty();
	}

	/**
	 * Returns a previously borrowed tool (by registry item ID) back into {@code (chestX, chestY, chestZ)}
	 * when standing within physical reach and an empty slot is available.
	 */
	default boolean returnBorrowedToolToChest(int chestX, int chestY, int chestZ, String borrowedItemId) {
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
