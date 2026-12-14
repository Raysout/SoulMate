package com.soulmate.client.screen;

import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.client.ui.CompanionClientResolver;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.core.component.CompanionInventoryContainer;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.menu.CompanionEquipmentMenu;
import com.soulmate.network.CompanionUiSnapshot;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.ToggleGiftC2SPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Full 32-slot Companion Equipment &amp; Backpack screen (276x202 Dark Deepslate + Warm Gold):
 * 6 Equipment slots with silhouettes + live 3D companion doll + 26 Backpack slots + 118px Cherished Gift (★) toggle.
 */
public final class CompanionEquipmentScreen extends AbstractContainerScreen<CompanionEquipmentMenu> {
	public CompanionEquipmentScreen(CompanionEquipmentMenu menu, Inventory playerInventory, Component title) {
		super(menu, playerInventory, title, 276, 202);
		this.titleLabelX = 10;
		this.titleLabelY = 6;
		this.inventoryLabelX = 57;
		this.inventoryLabelY = 101;
	}

	@Override
	protected void init() {
		super.init();
		addRenderableWidget(new SoulMateButton(
				this.leftPos + 152, this.topPos + 96, 118, 15,
				Component.translatable("screen.soulmate.bag.toggle_gift"),
				SoulMateButton.Style.PRIMARY_GOLD,
				btn -> toggleHoveredOrMainHandGift()));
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

		// Left Equipment & 3D Doll Card
		SoulMateTheme.drawFramedPanel(
				g, this.leftPos + 8, this.topPos + 16, 94, 78,
				SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);

		// Center 3D Companion Doll Pedestal inside left card
		int pedX = this.leftPos + 32;
		int pedY = this.topPos + 18;
		SoulMateTheme.drawPedestalBackdrop(g, pedX, pedY, 48, 73);
		CompanionUiSnapshot snap = SoulMateClientNetworking.latestSnapshot();
		CompanionClientResolver.renderCompanionDoll(
				g, pedX + 1, pedY + 1, pedX + 47, pedY + 72,
				mouseX, mouseY,
				snap != null ? snap.entityId() : -1,
				snap != null ? snap.profile().skinRef() : null);

		// Right Backpack Card
		SoulMateTheme.drawFramedPanel(
				g, this.leftPos + 105, this.topPos + 16, 165, 78,
				SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(this.font, Component.translatable("screen.soulmate.bag.backpack_label"),
				this.leftPos + 110, this.topPos + 21, SoulMateTheme.GOLD, false);

		// Draw crisp slot frames + empty gear silhouettes + golden gift highlight
		for (Slot slot : this.menu.slots) {
			int sx = this.leftPos + slot.x - 1;
			int sy = this.topPos + slot.y - 1;
			boolean isGift = slot.index < CompanionEquipmentMenu.COMPANION_SLOTS
					&& slot.hasItem() && ItemPolicy.isPersonalGift(slot.getItem());
			SoulMateTheme.drawSlotBox(g, sx, sy, 18, isGift);
			if (slot.index < CompanionInventoryContainer.EQUIP_SLOTS && !slot.hasItem()) {
				SoulMateTheme.drawSlotSilhouette(g, slot.index, sx + 1, sy + 1);
			}
		}
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.text(this.font, this.title, this.titleLabelX, this.titleLabelY, SoulMateTheme.GOLD_BRIGHT, false);
		g.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, SoulMateTheme.TEXT_SECONDARY, false);
	}
}
