package com.soulmate.client.ui.widget;

import com.soulmate.client.ui.SoulMateTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Custom Dark Deepslate + Warm Gold themed button with smooth frame-rate-independent hover lerp.
 * Overrides MC 26.3's {@link Button#extractContents} cleanly (since {@code extractWidgetRenderState} is final).
 */
public final class SoulMateButton extends Button {
	public enum Style {
		SECONDARY,
		PRIMARY_GOLD,
		TAB,
		DANGER,
		GHOST_ICON
	}

	private final Style style;
	private boolean selected;
	private float hoverT = 0.0f;
	private long lastNanos = System.nanoTime();

	public SoulMateButton(int x, int y, int width, int height, Component message, Style style, OnPress onPress) {
		super(x, y, width, height, message, onPress, Button.DEFAULT_NARRATION);
		this.style = style != null ? style : Style.SECONDARY;
	}

	public SoulMateButton setSelected(boolean selected) {
		this.selected = selected;
		return this;
	}

	public boolean isSelected() {
		return selected;
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (now - lastNanos) / 1_000_000_000.0f));
		lastNanos = now;

		float target = (this.active && this.isHoveredOrFocused()) ? 1.0f : 0.0f;
		hoverT = SoulMateTheme.lerp(hoverT, target, 1.0f - (float) Math.exp(-18.0 * dt));

		int baseBg;
		int hoverBg;
		int baseBorder;
		int hoverBorder;
		int textColor;

		if (!this.active) {
			baseBg = 0xB0151B23;
			hoverBg = baseBg;
			baseBorder = 0xFF2A3340;
			hoverBorder = baseBorder;
			textColor = SoulMateTheme.TEXT_MUTED;
		} else if (selected || style == Style.PRIMARY_GOLD) {
			baseBg = SoulMateTheme.GOLD_TINT_BG;
			hoverBg = 0xF53B3221;
			baseBorder = SoulMateTheme.GOLD;
			hoverBorder = SoulMateTheme.GOLD_BRIGHT;
			textColor = SoulMateTheme.GOLD_BRIGHT;
		} else if (style == Style.DANGER) {
			baseBg = 0xE62E1D21;
			hoverBg = 0xF5422329;
			baseBorder = 0xFF8C3A3A;
			hoverBorder = SoulMateTheme.ACCENT_RED;
			textColor = SoulMateTheme.lerpColor(0xFFFFB5B5, 0xFFFFFFFF, hoverT);
		} else if (style == Style.GHOST_ICON) {
			baseBg = SoulMateTheme.CARD_INNER;
			hoverBg = 0xF5382328;
			baseBorder = SoulMateTheme.BORDER_SLATE;
			hoverBorder = SoulMateTheme.ACCENT_RED;
			textColor = SoulMateTheme.lerpColor(SoulMateTheme.TEXT_SECONDARY, SoulMateTheme.TEXT_PRIMARY, hoverT);
		} else {
			baseBg = SoulMateTheme.CARD_BG;
			hoverBg = 0xF52D3847;
			baseBorder = SoulMateTheme.BORDER_SLATE;
			hoverBorder = SoulMateTheme.GOLD;
			textColor = SoulMateTheme.lerpColor(SoulMateTheme.TEXT_PRIMARY, SoulMateTheme.GOLD_BRIGHT, hoverT * 0.6f);
		}

		int bg = SoulMateTheme.lerpColor(baseBg, hoverBg, hoverT);
		int border = SoulMateTheme.lerpColor(baseBorder, hoverBorder, hoverT);

		int x = getX();
		int y = getY();
		int w = getWidth();
		int h = getHeight();

		g.fill(x, y, x + w, y + h, bg);
		g.fill(x, y, x + w, y + 1, border);
		g.fill(x, y + h - 1, x + w, y + h, border);
		g.fill(x, y, x + 1, y + h, border);
		g.fill(x + w - 1, y, x + w, y + h, border);

		if (style == Style.TAB && selected) {
			g.fill(x + 1, y, x + w - 1, y + 2, SoulMateTheme.GOLD_BRIGHT);
		} else if (selected || (style == Style.PRIMARY_GOLD && this.active)) {
			g.fill(x, y, x + 4, y + 1, SoulMateTheme.GOLD_BRIGHT);
			g.fill(x + w - 4, y, x + w, y + 1, SoulMateTheme.GOLD_BRIGHT);
		}

		Font font = Minecraft.getInstance().font;
		String label = getMessage().getString();
		int maxTextW = Math.max(8, w - 8);
		String display = font.width(label) <= maxTextW ? label : font.plainSubstrByWidth(label, maxTextW);
		int textX = x + (w - font.width(display)) / 2;
		int textY = y + (h - 8) / 2;
		g.text(font, display, textX, textY, textColor, false);
	}
}
