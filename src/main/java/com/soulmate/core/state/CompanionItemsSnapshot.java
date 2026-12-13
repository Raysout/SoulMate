package com.soulmate.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Deep-copied snapshot of a companion's 26-slot backpack and 6 equipment slots for {@link CompanionRecord}.
 */
public record CompanionItemsSnapshot(List<ItemStack> inventory, List<ItemStack> equipment) {
	public static final EquipmentSlot[] TRACKED_SLOTS = {
			EquipmentSlot.MAINHAND,
			EquipmentSlot.OFFHAND,
			EquipmentSlot.HEAD,
			EquipmentSlot.CHEST,
			EquipmentSlot.LEGS,
			EquipmentSlot.FEET
	};

	public static final CompanionItemsSnapshot EMPTY = new CompanionItemsSnapshot(List.of(), List.of());

	public static final Codec<CompanionItemsSnapshot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			InventoryComponent.LIST_CODEC.optionalFieldOf("inventory", List.of()).forGetter(CompanionItemsSnapshot::inventory),
			InventoryComponent.LIST_CODEC.optionalFieldOf("equipment", List.of()).forGetter(CompanionItemsSnapshot::equipment)
	).apply(instance, CompanionItemsSnapshot::new));

	public CompanionItemsSnapshot {
		inventory = copyList(inventory);
		equipment = copyList(equipment);
	}

	public static CompanionItemsSnapshot capture(CompanionEntity companion) {
		List<ItemStack> bag = new ArrayList<>(InventoryComponent.SIZE);
		for (int i = 0; i < InventoryComponent.SIZE; i++) {
			bag.add(companion.inventory().getSlot(i).copy());
		}
		List<ItemStack> equip = new ArrayList<>(TRACKED_SLOTS.length);
		for (EquipmentSlot slot : TRACKED_SLOTS) {
			equip.add(companion.getItemBySlot(slot).copy());
		}
		return new CompanionItemsSnapshot(bag, equip);
	}

	public void applyTo(CompanionEntity companion) {
		if (!inventory.isEmpty()) {
			companion.inventory().loadFromList(copyList(inventory));
		}
		int count = Math.min(TRACKED_SLOTS.length, equipment.size());
		for (int i = 0; i < count; i++) {
			ItemStack stack = equipment.get(i);
			companion.setItemSlot(TRACKED_SLOTS[i], stack != null ? stack.copy() : ItemStack.EMPTY);
		}
	}

	public static boolean sameContents(CompanionItemsSnapshot a, CompanionItemsSnapshot b) {
		if (a == b) {
			return true;
		}
		if (a == null || b == null) {
			return false;
		}
		return sameStackList(a.inventory, b.inventory, InventoryComponent.SIZE)
				&& sameStackList(a.equipment, b.equipment, TRACKED_SLOTS.length);
	}

	private static boolean sameStackList(List<ItemStack> first, List<ItemStack> second, int expectedSize) {
		for (int i = 0; i < expectedSize; i++) {
			ItemStack s1 = i < first.size() ? first.get(i) : ItemStack.EMPTY;
			ItemStack s2 = i < second.size() ? second.get(i) : ItemStack.EMPTY;
			if (!ItemStack.matches(s1, s2)) {
				return false;
			}
		}
		return true;
	}

	private static List<ItemStack> copyList(List<ItemStack> source) {
		if (source == null || source.isEmpty()) {
			return List.of();
		}
		List<ItemStack> out = new ArrayList<>(source.size());
		for (int i = 0; i < source.size(); i++) {
			ItemStack stack = source.get(i);
			out.add(stack != null ? stack.copy() : ItemStack.EMPTY);
		}
		return List.copyOf(out);
	}
}
