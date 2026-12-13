package com.soulmate.core.component;

import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Live 32-slot {@link Container} over all 6 companion equipment slots + 26 backpack slots:
 * <ul>
 *   <li>0: HEAD, 1: CHEST, 2: LEGS, 3: FEET, 4: MAINHAND, 5: OFFHAND</li>
 *   <li>6..31: Persistent backpack ({@link InventoryComponent})</li>
 * </ul>
 * Uses a dirty flag and flushes persistence on {@link #stopOpen(Player)} instead of re-encoding JSON on every click.
 */
public final class CompanionInventoryContainer implements Container {
	public static final int SLOT_HEAD = 0;
	public static final int SLOT_CHEST = 1;
	public static final int SLOT_LEGS = 2;
	public static final int SLOT_FEET = 3;
	public static final int SLOT_MAINHAND = 4;
	public static final int SLOT_OFFHAND = 5;
	public static final int EQUIP_SLOTS = 6;
	public static final int CONTAINER_SIZE = EQUIP_SLOTS + InventoryComponent.SIZE;

	public static final EquipmentSlot[] EQUIPMENT_ORDER = {
			EquipmentSlot.HEAD,
			EquipmentSlot.CHEST,
			EquipmentSlot.LEGS,
			EquipmentSlot.FEET,
			EquipmentSlot.MAINHAND,
			EquipmentSlot.OFFHAND
	};

	private final CompanionEntity companion;
	private boolean dirty = false;

	public CompanionInventoryContainer(CompanionEntity companion) {
		this.companion = companion;
	}

	public CompanionEntity companion() {
		return companion;
	}

	@Override
	public int getContainerSize() {
		return CONTAINER_SIZE;
	}

	@Override
	public boolean isEmpty() {
		for (EquipmentSlot slot : EQUIPMENT_ORDER) {
			if (!companion.getItemBySlot(slot).isEmpty()) {
				return false;
			}
		}
		for (int i = 0; i < InventoryComponent.SIZE; i++) {
			if (!companion.inventory().getSlot(i).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Override
	public ItemStack getItem(int slot) {
		if (slot >= 0 && slot < EQUIP_SLOTS) {
			return companion.getItemBySlot(EQUIPMENT_ORDER[slot]);
		}
		int bagIndex = slot - EQUIP_SLOTS;
		if (bagIndex >= 0 && bagIndex < InventoryComponent.SIZE) {
			return companion.inventory().getSlot(bagIndex);
		}
		return ItemStack.EMPTY;
	}

	@Override
	public ItemStack removeItem(int slot, int amount) {
		ItemStack current = getItem(slot);
		if (current.isEmpty() || amount <= 0) {
			return ItemStack.EMPTY;
		}
		ItemStack split = current.split(amount);
		if (current.isEmpty()) {
			setItem(slot, ItemStack.EMPTY);
		} else {
			setChanged();
		}
		return split;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		ItemStack current = getItem(slot);
		if (current.isEmpty()) {
			return ItemStack.EMPTY;
		}
		setItem(slot, ItemStack.EMPTY);
		return current;
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		ItemStack safe = stack != null ? stack : ItemStack.EMPTY;
		if (slot >= 0 && slot < EQUIP_SLOTS) {
			companion.setItemSlot(EQUIPMENT_ORDER[slot], safe);
			setChanged();
			return;
		}
		int bagIndex = slot - EQUIP_SLOTS;
		if (bagIndex >= 0 && bagIndex < InventoryComponent.SIZE) {
			companion.inventory().setSlot(bagIndex, safe);
			setChanged();
		}
	}

	@Override
	public void setChanged() {
		dirty = true;
	}

	public void flushIfDirty() {
		if (dirty) {
			dirty = false;
			companion.syncStateToManagerNow();
		}
	}

	@Override
	public boolean stillValid(Player player) {
		return companion.isAlive()
				&& player.level() == companion.level()
				&& companion.ownerUuid() != null
				&& companion.ownerUuid().equals(player.getUUID())
				&& player.distanceToSqr(companion) <= 10.0 * 10.0;
	}

	@Override
	public void clearContent() {
		for (EquipmentSlot slot : EQUIPMENT_ORDER) {
			companion.setItemSlot(slot, ItemStack.EMPTY);
		}
		for (int i = 0; i < InventoryComponent.SIZE; i++) {
			companion.inventory().setSlot(i, ItemStack.EMPTY);
		}
		setChanged();
	}
}
