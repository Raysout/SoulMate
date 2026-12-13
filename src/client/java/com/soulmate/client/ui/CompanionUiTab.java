package com.soulmate.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public interface CompanionUiTab {
	Identifier id();

	int order();

	Component title();

	default boolean isVisible(CompanionUiContext ctx) {
		return true;
	}

	void buildWidgets(CompanionUiContext ctx, int contentX, int contentY, int contentW, int contentH);

	void renderContent(
			GuiGraphicsExtractor g,
			Font font,
			CompanionUiContext ctx,
			int contentX,
			int contentY,
			int contentW,
			int contentH,
			int mouseX,
			int mouseY,
			float animProgress);
}
