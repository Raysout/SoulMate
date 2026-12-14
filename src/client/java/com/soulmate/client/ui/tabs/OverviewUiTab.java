package com.soulmate.client.ui.tabs;

import com.soulmate.SoulMateMod;
import com.soulmate.client.ui.CompanionClientResolver;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiFormatters;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.feature.tasks.UnloadToBaseTask;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;

/**
 * Variant 1 Main Dashboard Tab:
 * Left: Live 3D Companion Doll + Vanilla Hearts/Food Sprites + Trust Bar + Trait Chips
 * Center: 6 Gear Slots (with silhouettes &amp; tooltips) + Bag Preview + Unload to Base + Open Full Bag
 * Right: Active Order + Memory &amp; Waypoints (100% localized, gender-aware).
 */
public final class OverviewUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("overview");

	private static final String[] SLOT_TOOLTIP_KEYS = {
			"screen.soulmate.slot.head",
			"screen.soulmate.slot.chest",
			"screen.soulmate.slot.legs",
			"screen.soulmate.slot.feet",
			"screen.soulmate.slot.mainhand",
			"screen.soulmate.slot.offhand"
	};

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 10;
	}

	@Override
	public Component title() {
		return Component.translatable("screen.soulmate.tab.overview");
	}

	@Override
	public void buildWidgets(CompanionUiContext ctx, int x, int y, int w, int h) {
		int gap = 6;
		int col1W = Math.round((w - gap * 2) * 0.34f);
		int col2W = Math.round((w - gap * 2) * 0.32f);
		int col3W = w - gap * 2 - col1W - col2W;
		int midX = x + col1W + gap;
		int rightX = midX + col2W + gap;

		// Center column: "Unload to Base" + "Open Full Bag"
		ctx.addWidget(new SoulMateButton(
				midX + 6, y + h - 41, col2W - 12, 17,
				Component.translatable("screen.soulmate.menu.unload_to_base"),
				SoulMateButton.Style.SECONDARY,
				btn -> ctx.issueTask(UnloadToBaseTask.ID, Map.of())));
		ctx.addWidget(new SoulMateButton(
				midX + 6, y + h - 22, col2W - 12, 17,
				Component.translatable("screen.soulmate.menu.open_full_bag"),
				SoulMateButton.Style.PRIMARY_GOLD,
				btn -> ctx.openInventory()));

		// Right column: Cancel active order button
		SoulMateButton cancelBtn = new SoulMateButton(
				rightX + col3W - 56, y + 32, 50, 16,
				Component.translatable("screen.soulmate.menu.cancel"),
				SoulMateButton.Style.DANGER,
				btn -> ctx.cancelOrder());
		cancelBtn.active = CompanionUiFormatters.isActiveOrder(ctx.snapshot().activeSummary());
		ctx.addWidget(cancelBtn);

		// Right column: up to 3 quick Waypoint [Go] buttons
		List<String> waypoints = ctx.snapshot().waypoints();
		int wpLimit = Math.min(3, waypoints.size());
		for (int i = 0; i < wpLimit; i++) {
			String raw = waypoints.get(i);
			int sep = raw.indexOf('|');
			String wpName = sep > 0 ? raw.substring(0, sep) : raw;
			int rowY = y + 86 + i * 19;
			ctx.addWidget(new SoulMateButton(
					rightX + col3W - 44, rowY, 38, 16,
					Component.translatable("screen.soulmate.menu.go"),
					SoulMateButton.Style.SECONDARY,
					btn -> ctx.gotoWaypoint(wpName)));
		}
	}

	@Override
	public void renderContent(
			GuiGraphicsExtractor g,
			Font font,
			CompanionUiContext ctx,
			int x,
			int y,
			int w,
			int h,
			int mouseX,
			int mouseY,
			float anim) {
		CompanionUiSnapshot s = ctx.snapshot();
		boolean female = CompanionUiFormatters.isFemale(s.profile());

		int gap = 6;
		int col1W = Math.round((w - gap * 2) * 0.34f);
		int col2W = Math.round((w - gap * 2) * 0.32f);
		int col3W = w - gap * 2 - col1W - col2W;
		int midX = x + col1W + gap;
		int rightX = midX + col2W + gap;

		// === LEFT COLUMN: LIVE 3D DOLL, VANILLA HEARTS/FOOD, TRUST & TRAIT CHIPS ===
		SoulMateTheme.drawFramedPanel(g, x, y, col1W, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		Component bondText = CompanionUiFormatters.bondTier(s.bondTier(), female);
		String bondClip = font.plainSubstrByWidth(bondText.getString(), Math.max(30, col1W / 2 - 6));
		int bondW = font.width(bondClip);
		String statusClip = font.plainSubstrByWidth(
				Component.translatable("screen.soulmate.overview.status").getString(),
				Math.max(20, col1W - bondW - 20));
		g.text(font, statusClip, x + 6, y + 6, SoulMateTheme.GOLD, false);
		g.text(font, bondClip, x + col1W - bondW - 6, y + 6, SoulMateTheme.GOLD_BRIGHT, false);

		int pedX = x + 6;
		int pedY = y + 17;
		int pedW = col1W - 12;
		int pedH = Math.max(58, h - 88);
		SoulMateTheme.drawPedestalBackdrop(g, pedX, pedY, pedW, pedH);
		CompanionClientResolver.renderCompanionDoll(
				g, pedX + 2, pedY + 4, pedX + pedW - 2, pedY + pedH - 2,
				mouseX, mouseY, s.entityId(), s.profile().skinRef());

		// Subtle corner badges over pedestal: gender symbol (top-left) + localized mood (bottom-right, never overlapping nameplate)
		SoulMateTheme.drawChip(g, font, Component.literal(female ? "♀" : "♂"),
				pedX + 4, pedY + 4, 18, female ? SoulMateTheme.GOLD : SoulMateTheme.ACCENT_CYAN);
		Component moodText = CompanionUiFormatters.mood(s.mood(), female);
		int moodW = Math.min(pedW - 12, font.width(moodText) + 8);
		SoulMateTheme.drawChip(g, font, moodText, pedX + pedW - moodW - 4, pedY + pedH - 16, moodW, SoulMateTheme.GOLD_DARK);

		// Vanilla Hearts + Food Drumsticks + Trust Bar + Trait Chips
		int statY = pedY + pedH + 5;
		SoulMateTheme.drawHeartRow(g, x + 6, statY, s.health(), s.maxHealth());
		String hpStr = Math.round(s.health()) + "/" + Math.round(s.maxHealth());
		g.text(font, hpStr, x + col1W - font.width(hpStr) - 6, statY + 1, SoulMateTheme.TEXT_PRIMARY, false);

		statY += 12;
		SoulMateTheme.drawFoodRow(g, x + 6, statY, s.foodLevel());
		String foodStr = s.foodLevel() + "/20";
		g.text(font, foodStr, x + col1W - font.width(foodStr) - 6, statY + 1, SoulMateTheme.TEXT_PRIMARY, false);

		statY += 12;
		int trustPct = Math.max(0, Math.min(100, Math.round(s.trust())));
		g.text(font, Component.translatable("screen.soulmate.overview.trust_label"), x + 6, statY, SoulMateTheme.TEXT_SECONDARY, false);
		String pctStr = trustPct + "%";
		g.text(font, pctStr, x + col1W - font.width(pctStr) - 6, statY, SoulMateTheme.GOLD_BRIGHT, false);
		SoulMateTheme.drawProgressBar(g, x + 6, statY + 10, col1W - 12, 5, (trustPct / 100.0f) * anim, SoulMateTheme.ACCENT_GREEN);

		statY += 19;
		List<Component> chips = CompanionUiFormatters.traitChips(s.personalitySummary(), female);
		int chipX = x + 6;
		int maxChipEnd = x + col1W - 6;
		for (int i = 0; i < chips.size(); i++) {
			int avail = maxChipEnd - chipX;
			if (avail < 28) {
				break;
			}
			int used = SoulMateTheme.drawChip(g, font, chips.get(i), chipX, statY, avail,
					i == 0 ? SoulMateTheme.GOLD : SoulMateTheme.ACCENT_CYAN);
			chipX += used + 3;
		}

		// === CENTER COLUMN: 6 GEAR SLOTS (3x2 RACK) + BAG PREVIEW + TOOLTIPS ===
		SoulMateTheme.drawFramedPanel(g, midX, y, col2W, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.overview.equipment"), midX + 6, y + 6, SoulMateTheme.GOLD, false);

		// Compact 3x2 gear rack: [HEAD, LEGS, MAINHAND] / [CHEST, FEET, OFFHAND]
		int rackW = 18 * 3 + 6;
		int rackX = midX + (col2W - rackW) / 2;
		int rackY = y + 18;
		int[][] rackCoords = {
				{rackX, rackY},                 // 0: HEAD
				{rackX, rackY + 19},            // 1: CHEST
				{rackX + 19, rackY},            // 2: LEGS
				{rackX + 19, rackY + 19},       // 3: FEET
				{rackX + 42, rackY},            // 4: MAINHAND
				{rackX + 42, rackY + 19}        // 5: OFFHAND
		};
		for (int i = 0; i < rackCoords.length; i++) {
			int sx = rackCoords[i][0];
			int sy = rackCoords[i][1];
			String encoded = i < s.equippedItems().size() ? s.equippedItems().get(i) : "";
			boolean gift = isGiftPreview(encoded);
			boolean hovered = mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18;
			SoulMateTheme.drawSlotBox(g, sx, sy, 18, gift || hovered);
			ItemStack stack = parsePreviewStack(encoded);
			if (stack.isEmpty()) {
				SoulMateTheme.drawSlotSilhouette(g, i, sx + 1, sy + 1);
				if (hovered) {
					g.setComponentTooltipForNextFrame(font, List.of(Component.translatable(SLOT_TOOLTIP_KEYS[i])), mouseX, mouseY);
				}
			} else {
				renderPreviewStack(g, font, stack, gift, sx + 1, sy + 1);
				if (hovered) {
					g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
				}
			}
		}

		// Bag preview grid (6x3 when tall, 6x2 when compact)
		int bagCols = Math.min(6, Math.max(4, (col2W - 12) / 18));
		int bagRows = h >= 186 ? 3 : 2;
		int bagStartX = midX + (col2W - bagCols * 18) / 2;
		int bagStartY = rackY + 43;
		int visibleBag = Math.min(bagCols * bagRows, s.bagPreviewItems().size());
		for (int i = 0; i < visibleBag; i++) {
			int sx = bagStartX + (i % bagCols) * 18;
			int sy = bagStartY + (i / bagCols) * 18;
			String encoded = s.bagPreviewItems().get(i);
			boolean gift = isGiftPreview(encoded);
			boolean hovered = mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18;
			SoulMateTheme.drawSlotBox(g, sx, sy, 18, gift || hovered);
			ItemStack stack = parsePreviewStack(encoded);
			if (!stack.isEmpty()) {
				renderPreviewStack(g, font, stack, gift, sx + 1, sy + 1);
				if (hovered) {
					g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
				}
			}
		}

		// === RIGHT COLUMN: ACTIVE TASK & MEMORY / WAYPOINTS ===
		SoulMateTheme.drawFramedPanel(g, rightX, y, col3W, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.overview.activity"), rightX + 6, y + 6, SoulMateTheme.GOLD, false);

		SoulMateTheme.drawFramedPanel(g, rightX + 6, y + 17, col3W - 12, 36, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);
		Component taskComp = CompanionUiFormatters.activityStatus(s.activeSummary(), female);
		g.text(font, font.plainSubstrByWidth(taskComp.getString(), col3W - 72), rightX + 10, y + 22, SoulMateTheme.TEXT_PRIMARY, false);
		SoulMateTheme.drawProgressBar(g, rightX + 10, y + 39, col3W - 70, 5, s.activeProgress() * anim, SoulMateTheme.GOLD_BRIGHT);

		int memY = y + 58;
		SoulMateTheme.drawFramedPanel(g, rightX + 6, memY, col3W - 12, h - 64, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.overview.memory"), rightX + 10, memY + 5, SoulMateTheme.GOLD, false);

		Component homeVal = s.homeSummary().isBlank()
				? Component.translatable("screen.soulmate.common.none")
				: Component.literal(s.homeSummary());
		g.text(font, font.plainSubstrByWidth(
				Component.translatable("screen.soulmate.overview.home", homeVal).getString(), col3W - 20),
				rightX + 10, memY + 16, SoulMateTheme.TEXT_SECONDARY, false);

		List<String> waypoints = s.waypoints();
		if (waypoints.isEmpty()) {
			g.text(font, Component.translatable("screen.soulmate.overview.no_waypoints"),
					rightX + 10, memY + 31, SoulMateTheme.TEXT_MUTED, false);
		} else {
			int limit = Math.min(3, waypoints.size());
			for (int i = 0; i < limit; i++) {
				String raw = waypoints.get(i);
				int sep = raw.indexOf('|');
				String wpName = sep > 0 ? raw.substring(0, sep) : raw;
				Component wpLabel = CompanionUiFormatters.waypointDisplayName(wpName);
				int rowY = y + 89 + i * 19;
				g.text(font, font.plainSubstrByWidth("• " + wpLabel.getString(), col3W - 60),
						rightX + 10, rowY, SoulMateTheme.TEXT_PRIMARY, false);
			}
		}

		int footerY = y + h - 30;
		Component favFood = CompanionUiFormatters.itemDisplayName(s.favoriteFood());
		g.text(font, font.plainSubstrByWidth(
				Component.translatable("screen.soulmate.overview.fav_food", favFood).getString(), col3W - 20),
				rightX + 10, footerY, SoulMateTheme.TEXT_SECONDARY, false);
		g.text(font, Component.translatable("screen.soulmate.overview.world_stats", s.chestsCount(), s.dangerZonesCount()),
				rightX + 10, footerY + 11, SoulMateTheme.TEXT_MUTED, false);
	}

	private static boolean isGiftPreview(String encoded) {
		return encoded != null && encoded.endsWith("|1");
	}

	private static ItemStack parsePreviewStack(String encoded) {
		if (encoded == null || encoded.isBlank()) {
			return ItemStack.EMPTY;
		}
		String[] parts = encoded.split("\\|");
		if (parts.length < 2) {
			return ItemStack.EMPTY;
		}
		Identifier id = Identifier.tryParse(parts[0]);
		if (id == null) {
			return ItemStack.EMPTY;
		}
		Item item = BuiltInRegistries.ITEM.getValue(id);
		if (item == null || item == Items.AIR) {
			return ItemStack.EMPTY;
		}
		int count = 1;
		try {
			count = Math.max(1, Integer.parseInt(parts[1]));
		} catch (NumberFormatException ignored) {
		}
		return new ItemStack(item, count);
	}

	private static void renderPreviewStack(GuiGraphicsExtractor g, Font font, ItemStack stack, boolean gift, int x, int y) {
		g.fakeItem(stack, x, y);
		if (stack.getCount() > 1) {
			g.itemDecorations(font, stack, x, y);
		}
		if (gift) {
			g.text(font, "★", x + 10, y - 1, SoulMateTheme.GOLD_BRIGHT, false);
		}
	}
}
