package com.soulmate.core.component;

import com.mojang.serialization.Codec;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.util.SoulMateTags;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Persistent 26-slot companion backpack (paired with live main-hand slot 0 in {@link CompanionInventoryContainer}
 * for a full 27-slot 3-row inventory GUI).
 */
public final class InventoryComponent {
	public static final int SIZE = 26;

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

		// 1. Merge into compatible existing stacks
		for (int i = 0; i < SIZE && !remaining.isEmpty(); i++) {
			ItemStack existing = slots.get(i);
			if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, remaining)) {
				int max = Math.min(existing.getMaxStackSize(), 64);
				int space = max - existing.getCount();
				if (space > 0) {
					int move = Math.min(space, remaining.getCount());
					existing.grow(move);
					remaining.shrink(move);
				}
			}
		}

		// 2. Fill empty slots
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
		float bestScore = scoreTool(current, targetState);
		int bestSlot = -1;

		for (int i = 0; i < SIZE; i++) {
			ItemStack candidate = slots.get(i);
			if (candidate.isEmpty()) {
				continue;
			}
			float score = scoreTool(candidate, targetState);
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

	private static float scoreTool(ItemStack stack, BlockState state) {
		if (stack.isEmpty()) {
			return 1.0f;
		}
		float speed = stack.getDestroySpeed(state);
		boolean correct = stack.isCorrectToolForDrops(state);
		return (correct ? 100.0f : 0.0f) + speed;
	}

	public boolean tryConsumeBestFood(CompanionEntity companion) {
		int bestSlot = -1;
		int bestNutrition = 0;
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (stack.isEmpty() || !isEdible(stack)) {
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
		foodStack.shrink(1);
		if (foodStack.isEmpty()) {
			slots.set(bestSlot, ItemStack.EMPTY);
		}
		companion.heal(Math.max(2.0f, bestNutrition * 0.75f));
		companion.level().playSound(null, companion, SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.8f, 1.0f);
		return true;
	}

	public static boolean isEdible(ItemStack stack) {
		return !stack.isEmpty() && (stack.has(DataComponents.FOOD) || stack.is(SoulMateTags.COMPANION_EDIBLE));
	}

	/**
	 * Hands non-tool collected items from the companion's inventory to the owner.
	 */
	public int transferCollectedToOwner(CompanionEntity companion, ServerPlayer owner, int maxStacks) {
		int stacksGiven = 0;
		int itemsGiven = 0;
		for (int i = 0; i < SIZE && stacksGiven < maxStacks; i++) {
			ItemStack stack = slots.get(i);
			if (stack.isEmpty() || isEquipmentOrTool(stack)) {
				continue;
			}
			ItemStack toGive = stack.copy();
			int count = toGive.getCount();
			if (owner.getInventory().add(toGive)) {
				slots.set(i, ItemStack.EMPTY);
				itemsGiven += count;
				stacksGiven++;
			} else if (toGive.getCount() < count) {
				itemsGiven += (count - toGive.getCount());
				slots.set(i, toGive);
				stacksGiven++;
			} else {
				ItemEntity drop = new ItemEntity(
						owner.level(), owner.getX(), owner.getY() + 0.5, owner.getZ(), toGive);
				drop.setThrower(companion);
				drop.setPickUpDelay(40);
				owner.level().addFreshEntity(drop);
				slots.set(i, ItemStack.EMPTY);
				itemsGiven += count;
				stacksGiven++;
			}
		}
		return itemsGiven;
	}

	private static boolean isEquipmentOrTool(ItemStack stack) {
		return stack.isDamageableItem() && !isEdible(stack);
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
			ItemStack stack = slots.get(i);
			if (isEdible(stack)) {
				total += stack.getCount();
			}
		}
		return total;
	}

	public int countPlaceableBlocks() {
		return countPlaceableBlocks(null);
	}

	public int countPlaceableBlocks(CompanionEntity companion) {
		int total = 0;
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (isDisposableBuildingBlock(stack)) {
				total += stack.getCount();
			}
		}
		if (companion != null) {
			ItemStack mainHand = companion.getMainHandItem();
			if (isDisposableBuildingBlock(mainHand)) {
				total += mainHand.getCount();
			}
		}
		return total;
	}

	public Optional<BlockState> consumePlaceableBlock() {
		return consumePlaceableBlock(null);
	}

	public Optional<BlockState> consumePlaceableBlock(CompanionEntity companion) {
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (!isDisposableBuildingBlock(stack)) {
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
			if (isDisposableBuildingBlock(mainHand)) {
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

	public static boolean isDisposableBuildingBlock(ItemStack stack) {
		if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) {
			return false;
		}
		Block block = blockItem.getBlock();
		if (block instanceof EntityBlock || block instanceof FallingBlock) {
			return false;
		}
		BlockState state = block.defaultBlockState();
		return state.is(Blocks.COBBLESTONE) || state.is(Blocks.DIRT) || state.is(Blocks.COBBLED_DEEPSLATE)
				|| state.is(Blocks.DEEPSLATE) || state.is(Blocks.STONE) || state.is(Blocks.NETHERRACK)
				|| state.is(Blocks.SANDSTONE) || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE)
				|| state.is(Blocks.GRANITE) || state.is(Blocks.TUFF) || state.is(Blocks.COARSE_DIRT)
				|| state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL)
				|| state.is(Blocks.MUD) || state.is(Blocks.PACKED_MUD) || state.is(Blocks.BLACKSTONE)
				|| state.is(Blocks.BASALT) || state.is(Blocks.CALCITE) || state.is(Blocks.DRIPSTONE_BLOCK)
				|| state.is(Blocks.END_STONE) || state.is(Blocks.TERRACOTTA) || state.is(Blocks.SNOW_BLOCK)
				|| state.is(BlockTags.PLANKS);
	}

	public int countMatchingItems(String spec) {
		int total = 0;
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (!stack.isEmpty() && matchesItemSpec(stack, spec)) {
				total += stack.getCount();
			}
		}
		return total;
	}

	public int transferMatchingToOwner(CompanionEntity companion, ServerPlayer owner, String spec, int maxCount) {
		int remaining = Math.max(1, maxCount);
		int given = 0;
		for (int i = 0; i < SIZE && remaining > 0; i++) {
			ItemStack stack = slots.get(i);
			if (stack.isEmpty() || !matchesItemSpec(stack, spec)) {
				continue;
			}
			int take = Math.min(remaining, stack.getCount());
			ItemStack toGive = stack.copyWithCount(take);
			int before = toGive.getCount();
			if (owner.getInventory().add(toGive)) {
				stack.shrink(before);
				if (stack.isEmpty()) {
					slots.set(i, ItemStack.EMPTY);
				}
				given += before;
				remaining -= before;
			} else if (toGive.getCount() < before) {
				int moved = before - toGive.getCount();
				stack.shrink(moved);
				if (stack.isEmpty()) {
					slots.set(i, ItemStack.EMPTY);
				}
				given += moved;
				remaining -= moved;
			} else {
				ItemEntity drop = new ItemEntity(
						owner.level(), owner.getX(), owner.getY() + 0.5, owner.getZ(), toGive);
				drop.setThrower(companion);
				drop.setPickUpDelay(40);
				owner.level().addFreshEntity(drop);
				stack.shrink(before);
				if (stack.isEmpty()) {
					slots.set(i, ItemStack.EMPTY);
				}
				given += before;
				remaining -= before;
			}
		}
		return given;
	}

	public Map<String, Integer> snapshotItemCounts() {
		Map<String, Integer> counts = new HashMap<>();
		for (int i = 0; i < SIZE; i++) {
			ItemStack stack = slots.get(i);
			if (!stack.isEmpty()) {
				String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
				counts.merge(key, stack.getCount(), Integer::sum);
			}
		}
		return counts;
	}

	/**
	 * Hands over ONLY items gained since {@code beforeCounts} (optionally filtered by {@code itemSpec}),
	 * so completing a gather order never dumps pre-existing food, torches, blocks, or tools from the companion's bag.
	 */
	public int transferGainedToOwner(
			CompanionEntity companion,
			ServerPlayer owner,
			Map<String, Integer> beforeCounts,
			String optionalItemSpec) {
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
			if (stack.isEmpty() || isEquipmentOrTool(stack)) {
				continue;
			}
			if (hasFilter && !matchesItemSpec(stack, optionalItemSpec)) {
				continue;
			}
			String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			int allowed = remainingToGive.getOrDefault(key, 0);
			if (allowed <= 0) {
				continue;
			}
			int take = Math.min(allowed, stack.getCount());
			ItemStack toGive = stack.copyWithCount(take);
			int before = toGive.getCount();
			int moved;
			if (owner.getInventory().add(toGive)) {
				moved = before;
			} else if (toGive.getCount() < before) {
				moved = before - toGive.getCount();
			} else {
				ItemEntity drop = new ItemEntity(
						owner.level(), owner.getX(), owner.getY() + 0.5, owner.getZ(), toGive);
				drop.setThrower(companion);
				drop.setPickUpDelay(40);
				owner.level().addFreshEntity(drop);
				moved = before;
			}
			stack.shrink(moved);
			if (stack.isEmpty()) {
				slots.set(i, ItemStack.EMPTY);
			}
			remainingToGive.put(key, allowed - moved);
			totalGiven += moved;
		}
		return totalGiven;
	}

	public static boolean matchesItemSpec(ItemStack stack, String rawSpec) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		String spec = rawSpec == null ? "" : rawSpec.trim().toLowerCase(Locale.ROOT);
		if (spec.isEmpty() || spec.equals("any") || spec.equals("*")) {
			return !isEquipmentOrTool(stack);
		}
		if (spec.equals("food") || spec.equals("edible")) {
			return isEdible(stack);
		}
		if (spec.equals("wood") || spec.equals("logs")) {
			return stack.is(ItemTags.LOGS);
		}
		if (spec.startsWith("#")) {
			Identifier tagId = Identifier.tryParse(spec.substring(1));
			if (tagId == null) {
				return false;
			}
			TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
			return stack.is(tagKey);
		}
		Identifier itemKey = BuiltInRegistries.ITEM.getKey(stack.getItem());
		Identifier parsed = spec.indexOf(':') >= 0
				? Identifier.tryParse(spec)
				: Identifier.tryParse("minecraft:" + spec);
		if (parsed != null && itemKey.equals(parsed)) {
			return true;
		}
		return itemKey.getPath().contains(spec);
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
