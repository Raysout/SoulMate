package com.soulmate.core.menu;

import com.soulmate.core.component.CompanionInventoryContainer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

/**
 * Full 32-slot Companion Equipment &amp; Backpack menu (6 equipment slots + 26 backpack slots + 36 player slots).
 */
public final class CompanionEquipmentMenu extends AbstractContainerMenu {
	public static final int COMPANION_SLOTS = CompanionInventoryContainer.CONTAINER_SIZE; // 32

	private final Container container;

	public CompanionEquipmentMenu(int containerId, Inventory playerInventory) {
		this(containerId, playerInventory, new SimpleContainer(COMPANION_SLOTS));
	}

	public CompanionEquipmentMenu(int containerId, Inventory playerInventory, Container container) {
		super(SoulMateMenus.COMPANION_EQUIPMENT, containerId);
		checkContainerSize(container, COMPANION_SLOTS);
		this.container = container;
		container.startOpen(playerInventory.player);

		// 6 Equipment slots laid out as a crisp cross on the left (slots 0..5)
		addArmorSlot(container, CompanionInventoryContainer.SLOT_HEAD, 34, 18, EquipmentSlot.HEAD);
		addArmorSlot(container, CompanionInventoryContainer.SLOT_CHEST, 34, 38, EquipmentSlot.CHEST);
		addArmorSlot(container, CompanionInventoryContainer.SLOT_LEGS, 34, 58, EquipmentSlot.LEGS);
		addArmorSlot(container, CompanionInventoryContainer.SLOT_FEET, 34, 78, EquipmentSlot.FEET);
		addSlot(new Slot(container, CompanionInventoryContainer.SLOT_MAINHAND, 12, 38));
		addSlot(new Slot(container, CompanionInventoryContainer.SLOT_OFFHAND, 56, 38));

		// 26 Backpack slots laid out as 3 rows (9 + 9 + 8) on the right (slots 6..31)
		int bagSlot = CompanionInventoryContainer.EQUIP_SLOTS;
		for (int row = 0; row < 3; row++) {
			int cols = (row < 2) ? 9 : 8;
			for (int col = 0; col < cols; col++) {
				addSlot(new Slot(container, bagSlot++, 84 + col * 18, 28 + row * 18));
			}
		}

		// Player inventory (3 rows x 9) + hotbar (9) centered at bottom
		int playerInvX = 48;
		int playerInvY = 114;
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				addSlot(new Slot(playerInventory, col + row * 9 + 9, playerInvX + col * 18, playerInvY + row * 18));
			}
		}
		for (int col = 0; col < 9; col++) {
			addSlot(new Slot(playerInventory, col, playerInvX + col * 18, playerInvY + 58));
		}
	}

	private void addArmorSlot(Container container, int slotIndex, int x, int y, EquipmentSlot expected) {
		addSlot(new Slot(container, slotIndex, x, y) {
			@Override
			public int getMaxStackSize() {
				return 1;
			}

			@Override
			public boolean mayPlace(ItemStack stack) {
				Equippable eq = stack.get(DataComponents.EQUIPPABLE);
				return eq != null && eq.slot() == expected;
			}
		});
	}

	public Container container() {
		return container;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		ItemStack moved = ItemStack.EMPTY;
		Slot slot = this.slots.get(index);
		if (slot != null && slot.hasItem()) {
			ItemStack stack = slot.getItem();
			moved = stack.copy();
			if (index < COMPANION_SLOTS) {
				if (!this.moveItemStackTo(stack, COMPANION_SLOTS, this.slots.size(), true)) {
					return ItemStack.EMPTY;
				}
			} else {
				// Try matching armor slot first, then companion backpack
				Equippable eq = stack.get(DataComponents.EQUIPPABLE);
				boolean placedInArmor = false;
				if (eq != null) {
					int targetArmor = switch (eq.slot()) {
						case HEAD -> CompanionInventoryContainer.SLOT_HEAD;
						case CHEST -> CompanionInventoryContainer.SLOT_CHEST;
						case LEGS -> CompanionInventoryContainer.SLOT_LEGS;
						case FEET -> CompanionInventoryContainer.SLOT_FEET;
						default -> -1;
					};
					if (targetArmor >= 0) {
						placedInArmor = this.moveItemStackTo(stack, targetArmor, targetArmor + 1, false);
					}
				}
				if (!placedInArmor && !this.moveItemStackTo(
						stack, CompanionInventoryContainer.EQUIP_SLOTS, COMPANION_SLOTS, false)) {
					return ItemStack.EMPTY;
				}
			}
			if (stack.isEmpty()) {
				slot.setByPlayer(ItemStack.EMPTY);
			} else {
				slot.setChanged();
			}
		}
		return moved;
	}

	@Override
	public boolean stillValid(Player player) {
		return container.stillValid(player);
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		container.stopOpen(player);
		if (container instanceof CompanionInventoryContainer cic) {
			cic.flushIfDirty();
		}
	}
}
