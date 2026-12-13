package com.soulmate.client.ui.tabs;

import com.soulmate.SoulMateMod;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Variant 1 Main Dashboard Tab ("Главная ★"):
 * Left: Status, Vitals, Bond & Personality | Center: 6 Gear + 26 Bag Preview | Right: Active Task & Memory/Waypoints.
 * Zero AI chat clutter and zero giant orders grid (orders live in the [G] Radial Wheel).
 */
public final class OverviewUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("overview");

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
		int gap = 8;
		int colW = (w - gap * 2) / 3;
		int midX = x + colW + gap;
		int rightX = midX + colW + gap;

		// Center column: "Open Full Bag" button
		ctx.addWidget(Button.builder(
						Component.translatable("screen.soulmate.menu.open_full_bag"),
						btn -> ctx.openInventory())
				.bounds(midX + 6, y + h - 24, colW - 12, 18)
				.build());

		// Right column: Cancel active task button
		ctx.addWidget(Button.builder(
						Component.translatable("screen.soulmate.menu.cancel"),
						btn -> ctx.cancelOrder())
				.bounds(rightX + colW - 56, y + 32, 50, 16)
				.build());

		// Right column: up to 3 quick Waypoint [Go] buttons
		List<String> waypoints = ctx.snapshot().waypoints();
		int wpLimit = Math.min(3, waypoints.size());
		for (int i = 0; i < wpLimit; i++) {
			String raw = waypoints.get(i);
			int sep = raw.indexOf('|');
			String wpName = sep > 0 ? raw.substring(0, sep) : raw;
			int rowY = y + 86 + i * 20;
			ctx.addWidget(Button.builder(
							Component.translatable("screen.soulmate.menu.go"),
							btn -> ctx.gotoWaypoint(wpName))
					.bounds(rightX + colW - 44, rowY, 38, 16)
					.build());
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
		int gap = 8;
		int colW = (w - gap * 2) / 3;
		int midX = x + colW + gap;
		int rightX = midX + colW + gap;

		// === LEFT COLUMN: STATUS & BOND ===
		SoulMateTheme.drawFramedPanel(g, x, y, colW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.overview.status"), x + 8, y + 6, SoulMateTheme.GOLD, false);

		// Companion emblem / pedestal card
		int pedX = x + 8;
		int pedY = y + 20;
		int pedW = colW - 16;
		int pedH = 54;
		SoulMateTheme.drawFramedPanel(g, pedX, pedY, pedW, pedH, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);
		float sway = (float) Math.sin(System.currentTimeMillis() / 650.0) * 1.5f;
		g.centeredText(font, s.profile().name(), pedX + pedW / 2, pedY + 12 + Math.round(sway), SoulMateTheme.TEXT_PRIMARY);
		String genderLabel = s.profile().genderId().getPath();
		g.centeredText(font, genderLabel + " • " + s.bondTier(), pedX + pedW / 2, pedY + 28, SoulMateTheme.GOLD_BRIGHT);
		g.centeredText(font, s.personalitySummary(), pedX + pedW / 2, pedY + 41, SoulMateTheme.TEXT_SECONDARY);

		// Vitals bars (HP, Food, Trust)
		int statY = pedY + pedH + 8;
		float hpFrac = s.maxHealth() > 0.0f ? s.health() / s.maxHealth() : 1.0f;
		g.text(font, "HP: " + Math.round(s.health()) + "/" + Math.round(s.maxHealth()), x + 8, statY, SoulMateTheme.TEXT_PRIMARY, false);
		SoulMateTheme.drawProgressBar(g, x + 8, statY + 10, colW - 16, 6, hpFrac * anim, SoulMateTheme.ACCENT_RED);

		statY += 22;
		g.text(font, Component.translatable("screen.soulmate.menu.food", s.foodLevel()), x + 8, statY, SoulMateTheme.TEXT_PRIMARY, false);
		SoulMateTheme.drawProgressBar(g, x + 8, statY + 10, colW - 16, 6, (s.foodLevel() / 20.0f) * anim, SoulMateTheme.GOLD);

		statY += 22;
		int trustPct = Math.max(0, Math.min(100, Math.round(s.trust())));
		g.text(font, Component.translatable("screen.soulmate.overview.trust", trustPct, s.bondTier()),
				x + 8, statY, SoulMateTheme.TEXT_PRIMARY, false);
		SoulMateTheme.drawProgressBar(g, x + 8, statY + 10, colW - 16, 6, (trustPct / 100.0f) * anim, SoulMateTheme.ACCENT_GREEN);

		statY += 22;
		String moodKey = s.mood() >= 0.7f ? "screen.soulmate.mood.happy"
				: (s.mood() >= 0.4f ? "screen.soulmate.mood.calm" : "screen.soulmate.mood.tired");
		g.text(font, Component.translatable("screen.soulmate.overview.mood", Component.translatable(moodKey)),
				x + 8, statY, SoulMateTheme.TEXT_SECONDARY, false);

		// === CENTER COLUMN: EQUIPMENT CROSS (6) + BAG PREVIEW (26) ===
		SoulMateTheme.drawFramedPanel(g, midX, y, colW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.overview.equipment"), midX + 8, y + 6, SoulMateTheme.GOLD, false);

		int centerSlotX = midX + (colW - 18) / 2;
		int equipY = y + 20;
		// Cross: HEAD(0), CHEST(1), LEGS(2), FEET(3), MAINHAND(4) left, OFFHAND(5) right
		int[][] equipCoords = {
				{centerSlotX, equipY},
				{centerSlotX, equipY + 20},
				{centerSlotX, equipY + 40},
				{centerSlotX, equipY + 60},
				{centerSlotX - 24, equipY + 20},
				{centerSlotX + 24, equipY + 20}
		};
		for (int i = 0; i < equipCoords.length; i++) {
			int sx = equipCoords[i][0];
			int sy = equipCoords[i][1];
			String encoded = i < s.equippedItems().size() ? s.equippedItems().get(i) : "";
			boolean gift = isGiftPreview(encoded);
			SoulMateTheme.drawSlotBox(g, sx, sy, 18, gift);
			renderPreviewItem(g, font, encoded, sx + 1, sy + 1);
		}

		// Compact bag preview (up to 18 visible slots in 6x3 grid)
		int bagCols = 6;
		int bagStartX = midX + (colW - bagCols * 18) / 2;
		int bagStartY = equipY + 84;
		int visibleBag = Math.min(18, s.bagPreviewItems().size());
		for (int i = 0; i < visibleBag; i++) {
			int sx = bagStartX + (i % bagCols) * 18;
			int sy = bagStartY + (i / bagCols) * 18;
			String encoded = s.bagPreviewItems().get(i);
			boolean gift = isGiftPreview(encoded);
			SoulMateTheme.drawSlotBox(g, sx, sy, 18, gift);
			renderPreviewItem(g, font, encoded, sx + 1, sy + 1);
		}

		// === RIGHT COLUMN: ACTIVE TASK & MEMORY / WAYPOINTS ===
		SoulMateTheme.drawFramedPanel(g, rightX, y, colW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.overview.activity"), rightX + 8, y + 6, SoulMateTheme.GOLD, false);

		// Active task sub-card
		SoulMateTheme.drawFramedPanel(g, rightX + 6, y + 18, colW - 12, 36, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);
		String taskText = s.activeSummary().isBlank()
				? Component.translatable("screen.soulmate.menu.idle").getString()
				: s.activeSummary();
		g.text(font, font.plainSubstrByWidth(taskText, colW - 72), rightX + 10, y + 23, SoulMateTheme.TEXT_PRIMARY, false);
		SoulMateTheme.drawProgressBar(g, rightX + 10, y + 40, colW - 70, 6, s.activeProgress() * anim, SoulMateTheme.GOLD_BRIGHT);

		// Memory & Waypoints sub-card
		int memY = y + 60;
		SoulMateTheme.drawFramedPanel(g, rightX + 6, memY, colW - 12, h - 66, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.overview.memory"), rightX + 10, memY + 6, SoulMateTheme.GOLD, false);

		String homeStr = s.homeSummary().isBlank() ? "-" : s.homeSummary();
		g.text(font, font.plainSubstrByWidth("Home: " + homeStr, colW - 22), rightX + 10, memY + 17, SoulMateTheme.TEXT_SECONDARY, false);

		List<String> waypoints = s.waypoints();
		if (waypoints.isEmpty()) {
			g.text(font, Component.translatable("screen.soulmate.overview.no_waypoints"),
					rightX + 10, memY + 32, SoulMateTheme.TEXT_MUTED, false);
		} else {
			int limit = Math.min(3, waypoints.size());
			for (int i = 0; i < limit; i++) {
				String raw = waypoints.get(i);
				int sep = raw.indexOf('|');
				String wpName = sep > 0 ? raw.substring(0, sep) : raw;
				int rowY = y + 89 + i * 20;
				g.text(font, font.plainSubstrByWidth("• " + wpName, colW - 62), rightX + 10, rowY, SoulMateTheme.TEXT_PRIMARY, false);
			}
		}

		int footerY = y + h - 32;
		String fav = s.favoriteFood().isBlank() ? "-" : CompanionUiSnapshot.shortItemName(s.favoriteFood());
		g.text(font, font.plainSubstrByWidth("Food: " + fav, colW - 22), rightX + 10, footerY, SoulMateTheme.TEXT_SECONDARY, false);
		g.text(font, Component.translatable("screen.soulmate.overview.world_stats", s.chestsCount(), s.dangerZonesCount()),
				rightX + 10, footerY + 12, SoulMateTheme.TEXT_MUTED, false);
	}

	private static boolean isGiftPreview(String encoded) {
		return encoded != null && encoded.endsWith("|1");
	}

	private static void renderPreviewItem(GuiGraphicsExtractor g, Font font, String encoded, int x, int y) {
		if (encoded == null || encoded.isBlank()) {
			return;
		}
		String[] parts = encoded.split("\\|");
		if (parts.length < 2) {
			return;
		}
		Identifier id = Identifier.tryParse(parts[0]);
		if (id == null) {
			return;
		}
		Item item = BuiltInRegistries.ITEM.getValue(id);
		if (item == null || item == Items.AIR) {
			return;
		}
		int count = 1;
		try {
			count = Math.max(1, Integer.parseInt(parts[1]));
		} catch (NumberFormatException ignored) {
		}
		ItemStack stack = new ItemStack(item, count);
		g.fakeItem(stack, x, y);
		if (count > 1) {
			g.itemDecorations(font, stack, x, y);
		}
		if (parts.length >= 3 && "1".equals(parts[2])) {
			g.text(font, "★", x + 10, y - 1, SoulMateTheme.GOLD_BRIGHT, false);
		}
	}
}
