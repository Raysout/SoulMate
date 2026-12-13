package com.soulmate.client.ui.tabs;

import com.soulmate.SoulMateMod;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Clean Stage 7 seam tab registered under {@code soulmate:skills}.
 * Stage 7 replaces this registration in {@code CompanionUiTabRegistry} with zero edits to {@code CompanionMenuScreen}.
 */
public final class SkillsPlaceholderUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("skills");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 30;
	}

	@Override
	public Component title() {
		return Component.translatable("screen.soulmate.tab.skills");
	}

	@Override
	public void buildWidgets(CompanionUiContext ctx, int x, int y, int w, int h) {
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
		SoulMateTheme.drawFramedPanel(g, x, y, w, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.centeredText(font, Component.translatable("screen.soulmate.skills.coming_soon_title"),
				x + w / 2, y + h / 2 - 12, SoulMateTheme.GOLD_BRIGHT);
		g.centeredText(font, Component.translatable("screen.soulmate.skills.coming_soon_desc"),
				x + w / 2, y + h / 2 + 4, SoulMateTheme.TEXT_SECONDARY);
	}
}
