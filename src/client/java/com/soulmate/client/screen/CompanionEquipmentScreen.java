package com.soulmate.client.screen;

import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.core.component.CompanionInventoryContainer;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.menu.CompanionEquipmentMenu;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.ToggleGiftC2SPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Full 32-slot Companion Equipment &amp; Backpack screen (Dark Deepslate + Gold theme):
 * 6 Equipment slots (Head/Chest/Legs/Feet/MainHand/Offhand) + 26 Backpack slots + Cherished Gift (★) toggle.
 */
public final class CompanionEquipmentScreen extends AbstractContainerScreen<CompanionEquipmentMenu> {
	public CompanionEquipmentScreen(CompanionEquipmentMenu menu, Inventory playerInventory, Component title) {
		super(menu, playerInventory, title, 258, 196);
		this.titleLabelX = 10;
		this.titleLabelY = 6;
		this.inventoryLabelX = 48;
		this.inventoryLabelY = 102;
	}

	@Override
	protected void init() {
		super.init();
		addRenderableWidget(Button.builder(
						Component.translatable("screen.soulmate.bag.toggle_gift"),
						btn -> toggleHoveredOrMainHandGift())
				.bounds(this.leftPos + 150, this.topPos + 88, 98, 16)
				.build());
	}

	private void toggleHoveredOrMainHandGift() {
		int targetSlot = CompanionInventoryContainer.SLOT_MAINHAND;
		if (this.hoveredSlot != null && this.hoveredSlot.index < CompanionEquipmentMenu.COMPANION_SLOTS) {
			targetSlot = this.hoveredSlot.index;
		}
		if (ClientPlayNetworking.canSend(ToggleGiftC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new ToggleGiftC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, targetSlot));
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		SoulMateTheme.drawFramedPanel(
				g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight,
				SoulMateTheme.PANEL_BG, SoulMateTheme.GOLD_DARK, true);

		// Equipment section backdrop
		SoulMateTheme.drawFramedPanel(
				g, this.leftPos + 6, this.topPos + 14, 72, 86,
				SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);

		// Backpack section backdrop
		SoulMateTheme.drawFramedPanel(
				g, this.leftPos + 80, this.topPos + 14, 172, 72,
				SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(this.font, Component.translatable("screen.soulmate.bag.backpack_label"),
				this.leftPos + 84, this.topPos + 17, SoulMateTheme.GOLD, false);

		// Draw crisp slot frames + golden gift border on cherished items
		for (Slot slot : this.menu.slots) {
			int sx = this.leftPos + slot.x - 1;
			int sy = this.topPos + slot.y - 1;
			boolean isGift = slot.index < CompanionEquipmentMenu.COMPANION_SLOTS
					&& slot.hasItem() && ItemPolicy.isPersonalGift(slot.getItem());
			SoulMateTheme.drawSlotBox(g, sx, sy, 18, isGift);
		}
	}
}
