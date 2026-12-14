package com.soulmate.client.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.core.progression.ProgressionAndHomeService;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Renders all registered {@link CompanionHudWidgetRegistry.HudWidget}s in-game with localized stance/status and sprites.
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
				int cardW = 148;
				int cardH = 44;
				int x = 8;
				int y = 8;
				boolean female = CompanionUiFormatters.isFemale(s.profile());

				SoulMateTheme.drawFramedPanel(g, x, y, cardW, cardH, 0xCC1A212B, SoulMateTheme.GOLD_DARK, true);
				g.text(font, font.plainSubstrByWidth(s.profile().name(), 68), x + 6, y + 5, SoulMateTheme.TEXT_PRIMARY, false);

				Component stanceComp = CompanionUiFormatters.stanceDisplay(s.stanceName());
				String stanceStr = font.plainSubstrByWidth(stanceComp.getString(), 68);
				g.text(font, stanceStr, x + cardW - font.width(stanceStr) - 6, y + 5, SoulMateTheme.GOLD_BRIGHT, false);

				// Mini sprite icons + HP & Food bars
				g.blitSprite(RenderPipelines.GUI_TEXTURED, SoulMateTheme.HEART_FULL, x + 6, y + 16, 8, 8);
				float hpFrac = s.maxHealth() > 0.0f ? s.health() / s.maxHealth() : 1.0f;
				SoulMateTheme.drawProgressBar(g, x + 16, y + 17, 54, 5, hpFrac, SoulMateTheme.ACCENT_RED);

				g.blitSprite(RenderPipelines.GUI_TEXTURED, SoulMateTheme.FOOD_FULL, x + 76, y + 16, 8, 8);
				SoulMateTheme.drawProgressBar(g, x + 86, y + 17, 54, 5, s.foodLevel() / 20.0f, SoulMateTheme.GOLD);

				Component statusComp = CompanionUiFormatters.activityStatus(s.activeSummary(), female);
				g.text(font, font.plainSubstrByWidth(statusComp.getString(), cardW - 12),
						x + 6, y + 29, SoulMateTheme.TEXT_SECONDARY, false);

				// Stage 13: Compact Proactive Co-op badge below card when companion is actively assisting
				String coopBranch = extractCoopBranch(s);
				if (coopBranch != null) {
					Identifier bid = Identifier.tryParse(coopBranch);
					Component branchName = bid != null
							? Component.translatable("branch." + bid.getNamespace() + "." + bid.getPath() + ".name")
							: Component.literal(coopBranch);
					Component badge = Component.translatable("hud.soulmate.proactive_coop_badge", branchName);
					int bw = Math.min(cardW, font.width(badge) + 10);
					SoulMateTheme.drawFramedPanel(g, x, y + cardH + 3, bw, 14, 0xCC18262E, SoulMateTheme.ACCENT_CYAN, false);
					g.text(font, font.plainSubstrByWidth(badge.getString(), bw - 8),
							x + 5, y + cardH + 6, SoulMateTheme.ACCENT_CYAN, false);
				}
			}
		};
	}

	private static String extractCoopBranch(CompanionUiSnapshot s) {
		String raw = s.extraSections().get(ProgressionAndHomeService.UI_SECTION_ID);
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			JsonElement el = JsonParser.parseString(raw);
			if (el != null && el.isJsonObject()) {
				JsonObject obj = el.getAsJsonObject();
				if (obj.has("coop") && obj.get("coop").isJsonPrimitive()) {
					String v = obj.get("coop").getAsString();
					return v.isBlank() ? null : v;
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}
}
