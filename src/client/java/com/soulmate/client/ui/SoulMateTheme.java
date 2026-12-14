package com.soulmate.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * Centralized Dark Deepslate + Warm Gold design tokens, vanilla sprite constants, and smooth animation math.
 */
public final class SoulMateTheme {
	// Core palette
	public static final int BG_BACKDROP = 0x990A0E14;
	public static final int PANEL_BG = 0xF01C232D;
	public static final int CARD_BG = 0xE6242D3A;
	public static final int CARD_INNER = 0xCC181F28;
	public static final int SLOT_BG = 0xD9141A22;
	public static final int SLOT_BORDER = 0xFF394657;
	public static final int BORDER_OUTER = 0xFF0E131A;
	public static final int BORDER_SLATE = 0xFF3A4759;
	public static final int BORDER_SLATE_BRIGHT = 0xFF5A6D85;
	public static final int GOLD = 0xFFD9A84E;
	public static final int GOLD_BRIGHT = 0xFFF3CA73;
	public static final int GOLD_DARK = 0xFF7A5B22;
	public static final int GOLD_TINT_BG = 0xF02C261C;
	public static final int ACCENT_GREEN = 0xFF4EC978;
	public static final int ACCENT_RED = 0xFFD9534F;
	public static final int ACCENT_CYAN = 0xFF56C2D6;
	public static final int TEXT_PRIMARY = 0xFFF2F5FA;
	public static final int TEXT_SECONDARY = 0xFFAAB6C6;
	public static final int TEXT_MUTED = 0xFF6F7E91;

	// Verified MC 26.3 HUD & Equipment Slot Sprite IDs
	public static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
	public static final Identifier HEART_FULL = Identifier.withDefaultNamespace("hud/heart/full");
	public static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
	public static final Identifier FOOD_EMPTY = Identifier.withDefaultNamespace("hud/food_empty");
	public static final Identifier FOOD_FULL = Identifier.withDefaultNamespace("hud/food_full");
	public static final Identifier FOOD_HALF = Identifier.withDefaultNamespace("hud/food_half");

	public static final Identifier[] SLOT_SILHOUETTES = {
			InventoryMenu.EMPTY_ARMOR_SLOT_HELMET,
			InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
			InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
			InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS,
			Identifier.withDefaultNamespace("container/slot/sword"),
			InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD
	};

	private SoulMateTheme() {
	}

	public static float easeOutCubic(float t) {
		float clamped = Math.max(0.0f, Math.min(1.0f, t));
		float inv = 1.0f - clamped;
		return 1.0f - inv * inv * inv;
	}

	public static float easeOutBack(float t) {
		float clamped = Math.max(0.0f, Math.min(1.0f, t));
		float c1 = 1.35f;
		float c3 = c1 + 1.0f;
		float x = clamped - 1.0f;
		return 1.0f + c3 * x * x * x + c1 * x * x;
	}

	public static float lerp(float a, float b, float t) {
		return a + (b - a) * Math.max(0.0f, Math.min(1.0f, t));
	}

	public static int lerpColor(int argbA, int argbB, float t) {
		float c = Math.max(0.0f, Math.min(1.0f, t));
		int a = Math.round(((argbA >>> 24) & 0xFF) + (((argbB >>> 24) & 0xFF) - ((argbA >>> 24) & 0xFF)) * c);
		int r = Math.round(((argbA >>> 16) & 0xFF) + (((argbB >>> 16) & 0xFF) - ((argbA >>> 16) & 0xFF)) * c);
		int g = Math.round(((argbA >>> 8) & 0xFF) + (((argbB >>> 8) & 0xFF) - ((argbA >>> 8) & 0xFF)) * c);
		int b = Math.round((argbA & 0xFF) + ((argbB & 0xFF) - (argbA & 0xFF)) * c);
		return (a << 24) | (r << 16) | (g << 8) | b;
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

	public static void drawPedestalBackdrop(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		drawFramedPanel(g, x, y, w, h, CARD_INNER, BORDER_SLATE, false);
		g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF1A222D, 0xFF10151C);
		// Subtle pedestal shadow bar near floor
		int pad = Math.max(8, w / 5);
		int floorY = y + h - 7;
		g.fill(x + pad, floorY, x + w - pad, floorY + 3, 0x66000000);
		g.fill(x + pad + 3, floorY + 3, x + w - pad - 3, floorY + 4, 0x44D9A84E);
	}

	public static void drawSlotBox(GuiGraphicsExtractor g, int x, int y, int size, boolean highlighted) {
		g.fill(x, y, x + size, y + size, SLOT_BG);
		int b = highlighted ? GOLD : SLOT_BORDER;
		g.fill(x, y, x + size, y + 1, b);
		g.fill(x, y + size - 1, x + size, y + size, b);
		g.fill(x, y, x + 1, y + size, b);
		g.fill(x + size - 1, y, x + size, y + size, b);
	}

	public static void drawSlotSilhouette(GuiGraphicsExtractor g, int equipSlotIndex, int x, int y) {
		if (equipSlotIndex >= 0 && equipSlotIndex < SLOT_SILHOUETTES.length) {
			g.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SILHOUETTES[equipSlotIndex], x, y, 16, 16, 0x60AAB6C6);
		}
	}

	public static int drawChip(
			GuiGraphicsExtractor g, Font font, Component text, int x, int y, int maxW, int accentColor) {
		String clipped = font.plainSubstrByWidth(text.getString(), Math.max(12, maxW - 8));
		int w = Math.min(maxW, font.width(clipped) + 8);
		int h = 12;
		int border = withAlpha(accentColor, 0.78f);
		g.fill(x + 1, y, x + w - 1, y + h, CARD_INNER);
		g.fill(x, y + 1, x + w, y + h - 1, CARD_INNER);
		g.fill(x + 1, y, x + w - 1, y + 1, border);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, border);
		g.fill(x, y + 1, x + 1, y + h - 1, border);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
		g.text(font, clipped, x + 4, y + 2, TEXT_PRIMARY, false);
		return w;
	}

	public static void drawHeartRow(GuiGraphicsExtractor g, int x, int y, float health, float maxHealth) {
		int scaled = Math.max(0, Math.min(20, Math.round((maxHealth > 0.0f ? health / maxHealth : 1.0f) * 20.0f)));
		for (int i = 0; i < 10; i++) {
			int hx = x + i * 8;
			g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, hx, y, 9, 9);
			int threshold = (i + 1) * 2;
			if (scaled >= threshold) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_FULL, hx, y, 9, 9);
			} else if (scaled == threshold - 1) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_HALF, hx, y, 9, 9);
			}
		}
	}

	public static void drawFoodRow(GuiGraphicsExtractor g, int x, int y, int foodLevel) {
		int clamped = Math.max(0, Math.min(20, foodLevel));
		for (int i = 0; i < 10; i++) {
			int fx = x + i * 8;
			g.blitSprite(RenderPipelines.GUI_TEXTURED, FOOD_EMPTY, fx, y, 9, 9);
			int threshold = (i + 1) * 2;
			if (clamped >= threshold) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, FOOD_FULL, fx, y, 9, 9);
			} else if (clamped == threshold - 1) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, FOOD_HALF, fx, y, 9, 9);
			}
		}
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
