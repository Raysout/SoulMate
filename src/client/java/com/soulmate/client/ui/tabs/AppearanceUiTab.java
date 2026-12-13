package com.soulmate.client.ui.tabs;

import com.soulmate.SoulMateMod;
import com.soulmate.client.screen.FemaleGenderCompatScreen;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.compat.gender.WildfireGenderCompat;
import com.soulmate.core.component.ProfileComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class AppearanceUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("appearance");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 40;
	}

	@Override
	public Component title() {
		return Component.translatable("screen.soulmate.tab.appearance");
	}

	@Override
	public void buildWidgets(CompanionUiContext ctx, int x, int y, int w, int h) {
		ctx.addWidget(Button.builder(
						Component.translatable("screen.soulmate.appearance.edit_profile"),
						btn -> ctx.openCustomize())
				.bounds(x + 12, y + h - 32, 170, 20)
				.build());

		if (WildfireGenderCompat.isLoaded()) {
			ctx.addWidget(Button.builder(
							Component.translatable("screen.soulmate.appearance.fgm_settings"),
							btn -> {
								Minecraft mc = Minecraft.getInstance();
								mc.gui.setScreen(new FemaleGenderCompatScreen(mc.gui.screen()));
							})
					.bounds(x + 190, y + h - 32, 170, 20)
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
		ProfileComponent p = ctx.snapshot().profile();
		SoulMateTheme.drawFramedPanel(g, x, y, w, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.tab.appearance"), x + 12, y + 10, SoulMateTheme.GOLD, false);
		g.text(font, "Name: " + p.name(), x + 12, y + 32, SoulMateTheme.TEXT_PRIMARY, false);
		g.text(font, "Gender: " + p.genderId(), x + 12, y + 48, SoulMateTheme.TEXT_SECONDARY, false);
		g.text(font, "Voice Pack: " + p.voicePackId(), x + 12, y + 64, SoulMateTheme.TEXT_SECONDARY, false);
		g.text(font, "Skin: " + p.skinRef().sourceId() + " (" + p.skinRef().modelType() + ")",
				x + 12, y + 80, SoulMateTheme.TEXT_SECONDARY, false);
		g.text(font, Component.translatable("screen.soulmate.appearance.chat_hint", p.name()),
				x + 12, y + 104, SoulMateTheme.TEXT_MUTED, false);
	}
}
