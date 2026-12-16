package com.soulmate.client.ui;

import com.soulmate.SoulMateMod;
import com.soulmate.client.interaction.TactileInteractionClientController;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Stage 17 HUD widget rendering the interactive warm-gold tactile LMB aim prompt &amp; progress bar
 * around the crosshair, plus floating emotion-feedback chips on completion.
 */
public final class TactileAimHudWidget implements CompanionHudWidgetRegistry.HudWidget {
	public static final Identifier ID = SoulMateMod.id("tactile_aim");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 30;
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, CompanionUiSnapshot snapshot, int screenW, int screenH) {
		int cx = screenW / 2;
		int cy = screenH / 2;

		// 1. Crosshair tactile aim prompt + warm-gold progress bar
		Identifier hovered = TactileInteractionClientController.hoveredInteraction();
		if (hovered != null) {
			float prog = TactileInteractionClientController.progress();
			Component actionName = Component.translatable("interaction." + hovered.getNamespace() + "." + hovered.getPath() + ".name");
			Component prompt = Component.translatable("hud.soulmate.tactile_prompt", actionName);
			int pw = font.width(prompt) + 12;
			int px = cx - pw / 2;
			int py = cy + 14;
			SoulMateTheme.drawFramedPanel(g, px, py, pw, 15, 0xCC182028, SoulMateTheme.GOLD_DARK, false);
			g.text(font, prompt, px + 6, py + 4, SoulMateTheme.GOLD_BRIGHT, false);

			if (prog > 0.01f) {
				int barW = Math.max(56, pw - 8);
				SoulMateTheme.drawProgressBar(g, cx - barW / 2, py + 17, barW, 4, prog, SoulMateTheme.GOLD_BRIGHT);
			}
		}

		// 2. Floating emotion-feedback chip above crosshair
		TactileInteractionClientController.FeedbackChip chip = TactileInteractionClientController.activeFeedback();
		if (chip != null) {
			Component text = Component.translatable(chip.translationKey());
			int cw = font.width(text) + 14;
			int fx = cx - cw / 2;
			int fy = cy - 30;
			SoulMateTheme.drawFramedPanel(g, fx, fy, cw, 16, 0xDD1A212B, chip.accentRgb(), false);
			g.text(font, text, fx + 7, fy + 4, chip.accentRgb(), false);
		}
	}
}
