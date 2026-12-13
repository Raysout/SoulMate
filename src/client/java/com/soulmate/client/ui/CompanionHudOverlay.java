package com.soulmate.client.ui;

import com.soulmate.SoulMateMod;
import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Renders all registered {@link CompanionHudWidgetRegistry.HudWidget}s in-game when no blocking screen is open.
 */
public final class CompanionHudOverlay {
	public static final Identifier COMPACT_CARD_ID = SoulMateMod.id("compact_status_card");
	private static boolean hudEnabled = true;

	private CompanionHudOverlay() {
	}

	public static boolean isEnabled() {
		return hudEnabled;
	}

	public static boolean toggle() {
		hudEnabled = !hudEnabled;
		return hudEnabled;
	}

	public static void render(GuiGraphicsExtractor g) {
		if (!hudEnabled) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.screen() != null) {
			return;
		}
		CompanionUiSnapshot snapshot = SoulMateClientNetworking.latestSnapshot();
		if (snapshot == null) {
			return;
		}
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		Font font = mc.font;
		for (CompanionHudWidgetRegistry.HudWidget widget : CompanionHudWidgetRegistry.all()) {
			widget.render(g, font, snapshot, w, h);
		}
	}

	public static CompanionHudWidgetRegistry.HudWidget createCompactStatusCard() {
		return new CompanionHudWidgetRegistry.HudWidget() {
			@Override
			public Identifier id() {
				return COMPACT_CARD_ID;
			}

			@Override
			public int order() {
				return 10;
			}

			@Override
			public void render(GuiGraphicsExtractor g, Font font, CompanionUiSnapshot s, int screenW, int screenH) {
				int cardW = 136;
				int cardH = 44;
				int x = 8;
				int y = screenH - cardH - 8;

				SoulMateTheme.drawFramedPanel(g, x, y, cardW, cardH, 0xCC1A212B, SoulMateTheme.GOLD_DARK, true);
				g.text(font, s.profile().name(), x + 6, y + 5, SoulMateTheme.TEXT_PRIMARY, false);

				String stanceBadge = s.stanceName().toUpperCase();
				int badgeW = font.width(stanceBadge);
				g.text(font, stanceBadge, x + cardW - badgeW - 6, y + 5, SoulMateTheme.GOLD_BRIGHT, false);

				float hpFrac = s.maxHealth() > 0.0f ? s.health() / s.maxHealth() : 1.0f;
				SoulMateTheme.drawProgressBar(g, x + 6, y + 17, 60, 5, hpFrac, SoulMateTheme.ACCENT_RED);
				SoulMateTheme.drawProgressBar(g, x + 70, y + 17, 60, 5, s.foodLevel() / 20.0f, SoulMateTheme.GOLD);

				String status = s.activeSummary().isBlank()
						? Component.translatable("screen.soulmate.menu.idle").getString()
						: s.activeSummary();
				g.text(font, font.plainSubstrByWidth(status, cardW - 12), x + 6, y + 29, SoulMateTheme.TEXT_SECONDARY, false);
			}
		};
	}
}
