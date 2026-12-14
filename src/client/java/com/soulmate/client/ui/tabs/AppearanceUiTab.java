package com.soulmate.client.ui.tabs;

import com.soulmate.SoulMateMod;
import com.soulmate.client.screen.FemaleGenderCompatScreen;
import com.soulmate.client.ui.CompanionClientResolver;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiFormatters;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.compat.gender.WildfireGenderCompat;
import com.soulmate.core.component.ProfileComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Two-column Appearance Tab: live 3D companion doll on the left + fully localized profile summary &amp; themed controls on the right.
 */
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
		int leftW = Math.min(126, w / 3);
		int rightX = x + leftW + 8;
		int rightW = w - leftW - 8;

		boolean hasFgm = WildfireGenderCompat.isLoaded();
		if (hasFgm) {
			int btnW = (rightW - 22) / 2;
			ctx.addWidget(new SoulMateButton(
					rightX + 8, y + h - 28, btnW, 19,
					Component.translatable("screen.soulmate.appearance.edit_profile"),
					SoulMateButton.Style.PRIMARY_GOLD,
					btn -> ctx.openCustomize()));
			ctx.addWidget(new SoulMateButton(
					rightX + 14 + btnW, y + h - 28, btnW, 19,
					Component.translatable("screen.soulmate.appearance.fgm_settings"),
					SoulMateButton.Style.SECONDARY,
					btn -> {
						Minecraft mc = Minecraft.getInstance();
						mc.gui.setScreen(new FemaleGenderCompatScreen(mc.gui.screen()));
					}));
		} else {
			ctx.addWidget(new SoulMateButton(
					rightX + 8, y + h - 28, Math.min(200, rightW - 16), 19,
					Component.translatable("screen.soulmate.appearance.edit_profile"),
					SoulMateButton.Style.PRIMARY_GOLD,
					btn -> ctx.openCustomize()));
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
		var s = ctx.snapshot();
		ProfileComponent p = s.profile();
		int leftW = Math.min(126, w / 3);
		int rightX = x + leftW + 8;
		int rightW = w - leftW - 8;

		// Left: Live 3D Companion Doll showcase
		SoulMateTheme.drawPedestalBackdrop(g, x, y, leftW, h);
		CompanionClientResolver.renderCompanionDoll(
				g, x + 4, y + 6, x + leftW - 4, y + h - 6,
				mouseX, mouseY, s.entityId(), p.skinRef());

		// Right: Localized profile details
		SoulMateTheme.drawFramedPanel(g, rightX, y, rightW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.tab.appearance"), rightX + 10, y + 8, SoulMateTheme.GOLD, false);

		g.text(font, Component.translatable("screen.soulmate.appearance.field_name", p.name()),
				rightX + 10, y + 28, SoulMateTheme.TEXT_PRIMARY, false);
		g.text(font, Component.translatable("screen.soulmate.appearance.field_gender",
				CompanionUiFormatters.genderDisplay(p)), rightX + 10, y + 44, SoulMateTheme.TEXT_SECONDARY, false);
		g.text(font, Component.translatable("screen.soulmate.appearance.field_voice",
				CompanionUiFormatters.voicePackDisplay(p.voicePackId())), rightX + 10, y + 60, SoulMateTheme.TEXT_SECONDARY, false);
		g.text(font, Component.translatable("screen.soulmate.appearance.field_skin",
				CompanionUiFormatters.skinSourceDisplay(p.skinRef().sourceId()),
				CompanionUiFormatters.skinModelDisplay(p.skinRef().modelType())),
				rightX + 10, y + 76, SoulMateTheme.TEXT_SECONDARY, false);
		g.text(font, font.plainSubstrByWidth(
				Component.translatable("screen.soulmate.appearance.chat_hint", p.name()).getString(), rightW - 20),
				rightX + 10, y + 100, SoulMateTheme.TEXT_MUTED, false);
	}
}
