package com.soulmate.core.component;

import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Live 27-slot {@link Container} view over a companion's equipment and bag for vanilla {@code ChestMenu.threeRows}.
 * <ul>
 *   <li>Slot {@code 0}: Companion's live main hand ({@link EquipmentSlot#MAINHAND}) — placing a tool/weapon here equips it visually in 3D.</li>
 *   <li>Slots {@code 1..26}: Persistent backpack slots ({@link InventoryComponent}).</li>
 * </ul>
 */
public final class CompanionInventoryContainer implements Container {
	public static final int CONTAINER_SIZE = 27;

	private final CompanionEntity companion;

	public CompanionInventoryContainer(CompanionEntity companion) {
		this.companion = companion;
	}

	@Override
	public int getContainerSize() {
		return CONTAINER_SIZE;
	}

	@Override
	public boolean isEmpty() {
		if (!companion.getMainHandItem().isEmpty()) {
			return false;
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
		if (slot == 0) {
			return companion.getMainHandItem();
		}
		int bagIndex = slot - 1;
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
		if (slot == 0) {
			companion.setItemSlot(EquipmentSlot.MAINHAND, safe);
			setChanged();
			return;
		}
		int bagIndex = slot - 1;
		if (bagIndex >= 0 && bagIndex < InventoryComponent.SIZE) {
			companion.inventory().setSlot(bagIndex, safe);
			setChanged();
		}
	}

	@Override
	public void setChanged() {
		companion.syncStateToManagerNow();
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
		companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		for (int i = 0; i < InventoryComponent.SIZE; i++) {
			companion.inventory().setSlot(i, ItemStack.EMPTY);
		}
		setChanged();
	}
}
