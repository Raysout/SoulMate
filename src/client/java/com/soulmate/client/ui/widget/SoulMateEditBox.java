package com.soulmate.client.ui.widget;

import com.soulmate.client.ui.SoulMateTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * Custom Dark Deepslate + Warm Gold text box preserving full MC 26.3 IME, selection, and clipboard support.
 */
public final class SoulMateEditBox extends EditBox {
	public SoulMateEditBox(Font font, int x, int y, int width, int height, Component message) {
		super(font, x + 4, y + Math.max(2, (height - 8) / 2), Math.max(20, width - 8), Math.max(10, height - 4), message);
		setBordered(false);
		setTextColor(SoulMateTheme.TEXT_PRIMARY);
	}

	@Override
	public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		int bx = getX() - 4;
		int by = getY() - Math.max(2, (getHeight() - 6) / 2);
		int bw = getWidth() + 8;
		int bh = getHeight() + 4;
		int border = isFocused()
				? SoulMateTheme.GOLD_BRIGHT
				: (isHovered() ? SoulMateTheme.BORDER_SLATE_BRIGHT : SoulMateTheme.BORDER_SLATE);
		SoulMateTheme.drawFramedPanel(g, bx, by, bw, bh, SoulMateTheme.CARD_INNER, border, isFocused());
		super.extractWidgetRenderState(g, mouseX, mouseY, partialTick);
	}
}
