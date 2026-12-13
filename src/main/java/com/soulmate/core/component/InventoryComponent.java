package com.soulmate.core.component;

import com.mojang.serialization.Codec;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.world.WorldInteractionService;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Persistent 26-slot companion backpack (paired with live main-hand slot 0 in {@link CompanionInventoryContainer}
 * for a full 27-slot 3-row inventory GUI). Classification and matching rules live in {@link ItemPolicy}.
 */
public final class InventoryComponent {
	public static final int SIZE = 26;
	public static final int RESERVE_EDIBLE_ITEMS = 4;
	public static final int RESERVE_SCAFFOLD_BLOCKS = 8;
	public static final Codec<List<ItemStack>> LIST_CODEC = ItemStack.OPTIONAL_CODEC.listOf();

	private final NonNullList<ItemStack> slots = NonNullList.withSize(SIZE, ItemStack.EMPTY);

	public ItemStack getSlot(int index) {
		return slots.get(index);
	}

	public void setSlot(int index, ItemStack stack) {
		slots.set(index, stack != null ? stack : ItemStack.EMPTY);
	}

	public ItemStack addItem(ItemStack incoming) {
		if (incoming == null || incoming.isEmpty()) {
			return ItemStack.EMPTY;
		}
		ItemStack remaining = incoming.copy();
		for (int i = 0; i < SIZE && !remaining.isEmpty(); i++) {
			ItemStack existing = slots.get(i);
			if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, remaining)) {
				int space = Math.min(existing.getMaxStackSize(), 64) - existing.getCount();
				if (space > 0) {
					int move = Math.min(space, remaining.getCount());
					existing.grow(move);
					remaining.shrink(move);
				}
			}
		}
		for (int i = 0; i < SIZE && !remaining.isEmpty(); i++) {
			if (slots.get(i).isEmpty()) {
				int move = Math.min(remaining.getMaxStackSize(), remaining.getCount());
				slots.set(i, remaining.split(move));
			}
		}
		return remaining;
	}

	public boolean equipBestToolFor(CompanionEntity companion, BlockState targetState) {
		ItemStack current = companion.getMainHandItem();
		float bestScore = ItemPolicy.scoreTool(current, targetState);
		int bestSlot = -1;
		for (int i = 0; i < SIZE; i++) {
			ItemStack candidate = slots.get(i);
			if (candidate.isEmpty()) {
				continue;
			}
			float score = ItemPolicy.scoreTool(candidate, targetState);
			if (score > bestScore) {
				bestScore = score;
				bestSlot = i;
			}
		}
		if (bestSlot >= 0) {
			ItemStack chosen = slots.get(bestSlot);
			slots.set(bestSlot, current.copy());
			companion.setItemSlot(EquipmentSlot.MAINHAND, chosen);
			return true;
		}
		return false;
	}

	public boolean equipBestWeapon(CompanionEntity companion) {
		ItemStack current = companion.getMainHandItem();
		float bestDamage = ItemPolicy.weaponAttackDamage(current);
		int bestSlot = -1;
		for (int i = 0; i < SIZE; i++) {
			ItemStack candidate = slots.get(i);
			if (candidate.isEmpty()) {
				continue;
			}
			float dmg = ItemPolicy.weaponAttackDamage(candidate);
			if (dmg > bestDamage + 0.01f) {
				bestDamage = dmg;
				bestSlot = i;
			}
		}
		if (bestSlot >= 0) {
			ItemStack chosen = slots.get(bestSlot);
			slots.set(bestSlot, current.copy());
			companion.setItemSlot(EquipmentSlot.MAINHAND, chosen);
			return true;
		}
		return false;
	}

	public boolean equipBestArmor(CompanionEntity companion) {
		boolean equippedAny = false;
		for (int i = 0; i < SIZE; i++) {
			ItemStack candidate = slots.get(i);
			Optional<EquipmentSlot> slotOpt = ItemPolicy.armorSlotFor(candidate);
			if (slotOpt.isEmpty()) {
				continue;
			}
			EquipmentSlot slot = slotOpt.get();
			ItemStack current = companion.getItemBySlot(slot);
			float currentScore = ItemPolicy.scoreArmor(current, slot);
			float candidateScore = ItemPolicy.scoreArmor(candidate, slot);
			if (candidateScore > currentScore + 0.01f) {
				ItemStack toEquip = candidate.copyWithCount(1);
				candidate.shrink(1);
				if (candidate.isEmpty()) {
					slots.set(i, current.copy());
				} else if (!current.isEmpty()) {
					ItemStack leftover = addItem(current.copy());
					if (!leftover.isEmpty()) {
						// No space to store replaced armor: restore candidate and skip swap cleanly
						candidate.grow(1);
						continue;
					}
				}
				companion.setItemSlot(slot, toEquip);
				Equippable equippable = toEquip.get(DataComponents.EQUIPPABLE);
				if (equippable != null) {
					companion.level().playSound(null, companion, equippable.equipSound().value(), SoundSource.NEUTRAL, 0.65f, 1.0f);
				}
				equippedAny = true;
			}
		}
		// Auto-equip a Shield into OFFHAND if offhand is currently empty
		if (companion.getOffhandItem().isEmpty()) {
			for (int i = 0; i < SIZE; i++) {
				ItemStack candidate = slots.get(i);
				if (candidate.is(Items.SHIELD)) {
					ItemStack shield = candidate.copyWithCount(1);
					candidate.shrink(1);
					if (candidate.isEmpty()) {
						slots.set(i, ItemStack.EMPTY);
					}
					companion.setItemSlot(EquipmentSlot.OFFHAND, shield);
					companion.level().playSound(null, companion, SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.NEUTRAL, 0.65f, 1.0f);
					equippedAny = true;
					break;
				}
			}
		}
		return equippedAny;
	}

	public boolean equipTorchIfPresent(CompanionEntity companion) {
		ItemStack current = companion.getMainHandItem();
		if (isTorch(current)) {
			return true;
		}
		for (int i = 0; i < SIZE; i++) {
			ItemStack candidate = slots.get(i);
			if (isTorch(candidate)) {
				slots.set(i, current.copy());
				companion.setItemSlot(EquipmentSlot.MAINHAND, candidate);
				return true;
			}
		}
		return false;
	}

	private static boolean isTorch(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& (stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH) || stack.is(Items.LANTERN) || stack.is(Items.SOUL_LANTERN));
	}

	public boolean tryConsumeBestFood(CompanionEntity companion) {
		int bestSlot = -1;
		int bestNutrition = 0;
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (stack.isEmpty() || !ItemPolicy.isSafeSelfConsumeFood(stack)) {
				continue;
			}
			FoodProperties food = stack.get(DataComponents.FOOD);
			int nutrition = food != null ? food.nutrition() : 2;
			if (nutrition > bestNutrition) {
				bestNutrition = nutrition;
				bestSlot = i;
			}
		}
		if (bestSlot < 0) {
			return false;
		}
		ItemStack foodStack = slots.get(bestSlot);
		FoodProperties foodProps = foodStack.get(DataComponents.FOOD);
		var useRemainder = foodStack.get(DataComponents.USE_REMAINDER);
		float saturationGain = foodProps != null ? foodProps.saturation() : bestNutrition * 0.6f;
		foodStack.shrink(1);
		if (foodStack.isEmpty()) {
			slots.set(bestSlot, ItemStack.EMPTY);
		}
		// Return empty bowl/bottle from stew/honey via MC 26.3 DataComponents.USE_REMAINDER
		if (useRemainder != null) {
			ItemStack container = useRemainder.convertInto().create();
			if (!container.isEmpty()) {
				if (slots.get(bestSlot).isEmpty()) {
					slots.set(bestSlot, container);
				} else {
					ItemStack overflow = addItem(container);
					if (!overflow.isEmpty() && companion.level() instanceof net.minecraft.server.level.ServerLevel sl) {
						companion.spawnAtLocation(sl, overflow);
					}
				}
			}
		}
		companion.vitals().consumeFood(bestNutrition, saturationGain);
		companion.heal(Math.max(2.0f, bestNutrition * 0.75f));
		companion.level().playSound(null, companion, SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.8f, 1.0f);
		return true;
	}

	/**
	 * Pure helper for SmartInventoryPolicy: returns how many items from a stack may be offered generically
	 * while keeping at least {@code remainingReserve} items for the companion's own survival/scaffolding.
	 */
	public static int computeTransferableCount(int stackCount, int remainingReserve) {
		if (stackCount <= 0) {
			return 0;
		}
		int keep = Math.max(0, Math.min(stackCount, remainingReserve));
		return stackCount - keep;
	}

	public int transferCollectedToOwner(CompanionEntity companion, ServerPlayer owner, int maxStacks) {
		int stacksGiven = 0;
		int itemsGiven = 0;
		int edibleReserveLeft = RESERVE_EDIBLE_ITEMS;
		int scaffoldReserveLeft = RESERVE_SCAFFOLD_BLOCKS;
		for (int i = 0; i < SIZE && stacksGiven < maxStacks; i++) {
			ItemStack stack = slots.get(i);
			if (stack.isEmpty() || ItemPolicy.isEquipmentOrTool(stack)) {
				continue;
			}
			int transferable = stack.getCount();
			if (ItemPolicy.isEdible(stack) && edibleReserveLeft > 0) {
				transferable = computeTransferableCount(stack.getCount(), edibleReserveLeft);
				edibleReserveLeft = Math.max(0, edibleReserveLeft - (stack.getCount() - transferable));
			} else if (ItemPolicy.isDisposableBuildingBlock(stack) && scaffoldReserveLeft > 0) {
				transferable = computeTransferableCount(stack.getCount(), scaffoldReserveLeft);
				scaffoldReserveLeft = Math.max(0, scaffoldReserveLeft - (stack.getCount() - transferable));
			}
			if (transferable <= 0) {
				continue;
			}
			ItemStack toGive = stack.copyWithCount(transferable);
			WorldInteractionService.tossStackTowardOwner(companion, owner, toGive);
			stack.shrink(transferable);
			if (stack.isEmpty()) {
				slots.set(i, ItemStack.EMPTY);
			}
			itemsGiven += transferable;
			stacksGiven++;
		}
		return itemsGiven;
	}

	public int transferMatchingToOwner(CompanionEntity companion, ServerPlayer owner, String spec, int maxCount) {
		int remaining = Math.max(1, maxCount);
		int given = 0;
		for (int i = 0; i < SIZE && remaining > 0; i++) {
			ItemStack stack = slots.get(i);
			if (stack.isEmpty() || !ItemPolicy.matchesItemSpec(stack, spec)) {
				continue;
			}
			int take = Math.min(remaining, stack.getCount());
			WorldInteractionService.tossStackTowardOwner(companion, owner, stack.copyWithCount(take));
			stack.shrink(take);
			if (stack.isEmpty()) {
				slots.set(i, ItemStack.EMPTY);
			}
			given += take;
			remaining -= take;
		}
		return given;
	}

	public int transferGainedToOwner(
			CompanionEntity companion, ServerPlayer owner, Map<String, Integer> beforeCounts, String optionalItemSpec) {
		Map<String, Integer> currentCounts = snapshotItemCounts();
		Map<String, Integer> remainingToGive = new HashMap<>();
		for (Map.Entry<String, Integer> entry : currentCounts.entrySet()) {
			int prev = beforeCounts != null ? beforeCounts.getOrDefault(entry.getKey(), 0) : 0;
			int gained = entry.getValue() - prev;
			if (gained > 0) {
				remainingToGive.put(entry.getKey(), gained);
			}
		}
		if (remainingToGive.isEmpty()) {
			return 0;
		}
		boolean hasFilter = optionalItemSpec != null && !optionalItemSpec.isBlank();
		int totalGiven = 0;
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (stack.isEmpty() || ItemPolicy.isEquipmentOrTool(stack)
					|| (hasFilter && !ItemPolicy.matchesItemSpec(stack, optionalItemSpec))) {
				continue;
			}
			String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			int allowed = remainingToGive.getOrDefault(key, 0);
			if (allowed <= 0) {
				continue;
			}
			int take = Math.min(allowed, stack.getCount());
			WorldInteractionService.tossStackTowardOwner(companion, owner, stack.copyWithCount(take));
			stack.shrink(take);
			if (stack.isEmpty()) {
				slots.set(i, ItemStack.EMPTY);
			}
			remainingToGive.put(key, allowed - take);
			totalGiven += take;
		}
		return totalGiven;
	}

	public int countTotalItems() {
		int total = 0;
		for (int i = 0; i < SIZE; i++) {
			total += slots.get(i).getCount();
		}
		return total;
	}

	public int countEdibleItems() {
		int total = 0;
		for (int i = 0; i < SIZE; i++) {
			if (ItemPolicy.isEdible(slots.get(i))) {
				total += slots.get(i).getCount();
			}
		}
		return total;
	}

	public int countMatchingItems(String spec) {
		int total = 0;
		for (int i = 0; i < SIZE; i++) {
			if (ItemPolicy.matchesItemSpec(slots.get(i), spec)) {
				total += slots.get(i).getCount();
			}
		}
		return total;
	}

	public int countPlaceableBlocks(CompanionEntity companion) {
		int total = 0;
		for (int i = 0; i < SIZE; i++) {
			if (ItemPolicy.isDisposableBuildingBlock(slots.get(i))) {
				total += slots.get(i).getCount();
			}
		}
		if (companion != null && ItemPolicy.isDisposableBuildingBlock(companion.getMainHandItem())) {
			total += companion.getMainHandItem().getCount();
		}
		return total;
	}

	public Optional<BlockState> consumePlaceableBlock(CompanionEntity companion) {
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (!ItemPolicy.isDisposableBuildingBlock(stack)) {
				continue;
			}
			Block block = ((BlockItem) stack.getItem()).getBlock();
			stack.shrink(1);
			if (stack.isEmpty()) {
				slots.set(i, ItemStack.EMPTY);
			}
			return Optional.of(block.defaultBlockState());
		}
		if (companion != null) {
			ItemStack mainHand = companion.getMainHandItem();
			if (ItemPolicy.isDisposableBuildingBlock(mainHand)) {
				Block block = ((BlockItem) mainHand.getItem()).getBlock();
				mainHand.shrink(1);
				if (mainHand.isEmpty()) {
					companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				}
				return Optional.of(block.defaultBlockState());
			}
		}
		return Optional.empty();
	}

	public int occupiedSlotCount() {
		int occupied = 0;
		for (int i = 0; i < SIZE; i++) {
			if (!slots.get(i).isEmpty()) {
				occupied++;
			}
		}
		return occupied;
	}

	public boolean hasMeleeWeapon(CompanionEntity companion) {
		if (companion != null && isRealMeleeWeapon(companion.getMainHandItem())) {
			return true;
		}
		for (int i = 0; i < SIZE; i++) {
			if (isRealMeleeWeapon(slots.get(i))) {
				return true;
			}
		}
		return false;
	}

	private static boolean isRealMeleeWeapon(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& !ItemPolicy.isRangedWeapon(stack)
				&& ItemPolicy.weaponAttackDamage(stack) >= 3.5f;
	}

	public boolean hasRangedWeaponAndArrows(CompanionEntity companion) {
		boolean hasBow = companion != null && ItemPolicy.isRangedWeapon(companion.getMainHandItem());
		boolean hasArrow = companion != null && ItemPolicy.isArrow(companion.getOffhandItem());
		for (int i = 0; i < SIZE && (!hasBow || !hasArrow); i++) {
			ItemStack stack = slots.get(i);
			if (!hasBow && ItemPolicy.isRangedWeapon(stack)) {
				hasBow = true;
			}
			if (!hasArrow && ItemPolicy.isArrow(stack)) {
				hasArrow = true;
			}
		}
		return hasBow && hasArrow;
	}

	public boolean equipRangedWeapon(CompanionEntity companion) {
		if (companion == null) {
			return false;
		}
		if (ItemPolicy.isRangedWeapon(companion.getMainHandItem())) {
			return true;
		}
		for (int i = 0; i < SIZE; i++) {
			ItemStack candidate = slots.get(i);
			if (ItemPolicy.isRangedWeapon(candidate)) {
				ItemStack oldMain = companion.getMainHandItem().copy();
				slots.set(i, oldMain);
				companion.setItemSlot(EquipmentSlot.MAINHAND, candidate);
				return true;
			}
		}
		return false;
	}

	public ItemStack consumeOneArrow(CompanionEntity companion) {
		if (companion != null && ItemPolicy.isArrow(companion.getOffhandItem())) {
			ItemStack off = companion.getOffhandItem();
			ItemStack single = off.copyWithCount(1);
			off.shrink(1);
			if (off.isEmpty()) {
				companion.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			}
			return single;
		}
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (ItemPolicy.isArrow(stack)) {
				ItemStack single = stack.copyWithCount(1);
				stack.shrink(1);
				if (stack.isEmpty()) {
					slots.set(i, ItemStack.EMPTY);
				}
				return single;
			}
		}
		return ItemStack.EMPTY;
	}

	public Map<String, Integer> snapshotItemCounts() {
		Map<String, Integer> counts = new HashMap<>();
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (!stack.isEmpty()) {
				counts.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
			}
		}
		return counts;
	}

	public List<ItemStack> toList() {
		List<ItemStack> out = new ArrayList<>(SIZE);
		for (int i = 0; i < SIZE; i++) {
			out.add(slots.get(i).copy());
		}
		return out;
	}

	public void loadFromList(List<ItemStack> list) {
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = (list != null && i < list.size()) ? list.get(i) : ItemStack.EMPTY;
			slots.set(i, stack != null ? stack.copy() : ItemStack.EMPTY);
		}
		if (list != null) {
			for (int i = SIZE; i < list.size(); i++) {
				ItemStack extra = list.get(i);
				if (extra != null && !extra.isEmpty()) {
					addItem(extra);
				}
			}
		}
	}
}
