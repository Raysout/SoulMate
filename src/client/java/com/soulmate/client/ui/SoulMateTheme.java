package com.soulmate.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Centralized Dark Deepslate + Warm Gold design tokens and smooth animation math for SoulMate UI.
 * All screens, tabs, radial wheel, and HUD widgets read from this single class so restyling later is trivial.
 */
public final class SoulMateTheme {
	// Core palette (Dark Deepslate + Warm Gold accents)
	public static final int BG_BACKDROP = 0x990A0E14;
	public static final int PANEL_BG = 0xF01C232D;
	public static final int CARD_BG = 0xE6242D3A;
	public static final int CARD_INNER = 0xCC181F28;
	public static final int SLOT_BG = 0xD9141A22;
	public static final int SLOT_BORDER = 0xFF394657;
	public static final int BORDER_OUTER = 0xFF0E131A;
	public static final int BORDER_SLATE = 0xFF3A4759;
	public static final int GOLD = 0xFFD9A84E;
	public static final int GOLD_BRIGHT = 0xFFF3CA73;
	public static final int GOLD_DARK = 0xFF7A5B22;
	public static final int ACCENT_GREEN = 0xFF4EC978;
	public static final int ACCENT_RED = 0xFFD9534F;
	public static final int ACCENT_CYAN = 0xFF56C2D6;
	public static final int TEXT_PRIMARY = 0xFFF2F5FA;
	public static final int TEXT_SECONDARY = 0xFFAAB6C6;
	public static final int TEXT_MUTED = 0xFF6F7E91;

	private SoulMateTheme() {
	}

	public static float easeOutCubic(float t) {
		float clamped = Math.max(0.0f, Math.min(1.0f, t));
		float inv = 1.0f - clamped;
		return 1.0f - inv * inv * inv;
	}

	public static float lerp(float a, float b, float t) {
		return a + (b - a) * Math.max(0.0f, Math.min(1.0f, t));
	}

	public static int withAlpha(int argb, float alphaScale) {
		int baseA = (argb >>> 24) & 0xFF;
		int scaledA = Math.max(0, Math.min(255, Math.round(baseA * Math.max(0.0f, Math.min(1.0f, alphaScale)))));
		return (scaledA << 24) | (argb & 0x00FFFFFF);
	}

	public static void drawFramedPanel(
			GuiGraphicsExtractor g, int x, int y, int w, int h, int bgColor, int borderColor, boolean goldCorners) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER_OUTER);
		g.fill(x, y, x + w, y + h, bgColor);
		g.fill(x, y, x + w, y + 1, borderColor);
		g.fill(x, y + h - 1, x + w, y + h, borderColor);
		g.fill(x, y, x + 1, y + h, borderColor);
		g.fill(x + w - 1, y, x + w, y + h, borderColor);
		if (goldCorners) {
			int c = GOLD;
			g.fill(x, y, x + 6, y + 1, c);
			g.fill(x, y, x + 1, y + 6, c);
			g.fill(x + w - 6, y, x + w, y + 1, c);
			g.fill(x + w - 1, y, x + w, y + 6, c);
			g.fill(x, y + h - 1, x + 6, y + h, c);
			g.fill(x, y + h - 6, x + 1, y + h, c);
			g.fill(x + w - 6, y + h - 1, x + w, y + h, c);
			g.fill(x + w - 1, y + h - 6, x + w, y + h, c);
		}
	}

	public static void drawSlotBox(GuiGraphicsExtractor g, int x, int y, int size, boolean highlighted) {
		g.fill(x, y, x + size, y + size, SLOT_BG);
		int b = highlighted ? GOLD : SLOT_BORDER;
		g.fill(x, y, x + size, y + 1, b);
		g.fill(x, y + size - 1, x + size, y + size, b);
		g.fill(x, y, x + 1, y + size, b);
		g.fill(x + size - 1, y, x + size, y + size, b);
	}

	public static void drawProgressBar(
			GuiGraphicsExtractor g, int x, int y, int w, int h, float fraction, int fillColor) {
		float f = Math.max(0.0f, Math.min(1.0f, fraction));
		g.fill(x, y, x + w, y + h, CARD_INNER);
		int fillW = Math.round((w - 2) * f);
		if (fillW > 0) {
			g.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, fillColor);
		}
		g.fill(x, y, x + w, y + 1, BORDER_SLATE);
		g.fill(x, y + h - 1, x + w, y + h, BORDER_SLATE);
	}
}
