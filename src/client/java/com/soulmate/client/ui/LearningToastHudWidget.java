package com.soulmate.client.ui;

import com.soulmate.SoulMateMod;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Animated top-center golden HUD toast displayed when the companion experiences a visible
 * learning moment (e.g. unlocking a life branch via observation).
 */
public final class LearningToastHudWidget implements CompanionHudWidgetRegistry.HudWidget {
	public static final Identifier ID = SoulMateMod.id("learning_toast");
	private static final long DISPLAY_DURATION_MS = 4500L;

	private static volatile ToastEntry activeToast = null;

	private record ToastEntry(
			Identifier branchId,
			int newLevel,
			boolean viaObservation,
			String companionName,
			long shownAtMs) {
	}

	public static void show(Identifier branchId, int newLevel, boolean viaObservation, String companionName) {
		if (branchId == null) {
			return;
		}
		activeToast = new ToastEntry(branchId, Math.max(1, newLevel), viaObservation,
				companionName != null ? companionName : "", System.currentTimeMillis());
	}

	public static void clear() {
		activeToast = null;
	}

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 25;
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, CompanionUiSnapshot snapshot, int screenW, int screenH) {
		ToastEntry toast = activeToast;
		if (toast == null) {
			return;
		}
		long elapsed = System.currentTimeMillis() - toast.shownAtMs();
		if (elapsed >= DISPLAY_DURATION_MS) {
			activeToast = null;
			return;
		}
		float slide;
		if (elapsed < 350L) {
			slide = elapsed / 350.0f;
		} else if (elapsed > DISPLAY_DURATION_MS - 450L) {
			slide = Math.max(0.0f, (DISPLAY_DURATION_MS - elapsed) / 450.0f);
		} else {
			slide = 1.0f;
		}

		Component branchName = Component.translatable(
				"branch." + toast.branchId().getNamespace() + "." + toast.branchId().getPath() + ".name");
		Component title = Component.translatable(
				toast.viaObservation() ? "hud.soulmate.learning_toast.observed" : "hud.soulmate.learning_toast.practiced",
				branchName, toast.newLevel());
		Component subtitle = Component.translatable("hud.soulmate.learning_toast.subtitle", toast.companionName());

		int textW = Math.max(font.width(title), font.width(subtitle));
		int boxW = Math.max(190, textW + 24);
		int boxH = 30;
		int x = (screenW - boxW) / 2;
		int y = (int) (-boxH + (boxH + 10) * slide);

		SoulMateTheme.drawFramedPanel(g, x, y, boxW, boxH, 0xE61A2029, SoulMateTheme.GOLD_BRIGHT, true);
		g.text(font, title, x + (boxW - font.width(title)) / 2, y + 6, SoulMateTheme.GOLD_BRIGHT, false);
		g.text(font, subtitle, x + (boxW - font.width(subtitle)) / 2, y + 17, SoulMateTheme.TEXT_SECONDARY, false);
	}
}
