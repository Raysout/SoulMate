package com.soulmate.client.screen;

import com.soulmate.client.ui.CompanionRadialActionRegistry;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Smoothly animated Radial Orders &amp; Requests Wheel (opened via dedicated keybind [G]).
 * Built dynamically from {@link CompanionRadialActionRegistry} so new orders/requests/addons appear automatically.
 */
public final class CompanionRadialOrdersScreen extends Screen {
	private static final long OPEN_ANIM_NANOS = 170_000_000L;
	private static final float RING_RADIUS = 88.0f;
	private static final float INNER_DEADZONE_SQ = 26.0f * 26.0f;
	private static final int CARD_W = 86;
	private static final int CARD_H = 34;

	private final CompanionUiSnapshot snapshot;
	private final List<CompanionRadialActionRegistry.RadialAction> actions;
	private final float[] hoverLerp;
	private final long openStartNanos = System.nanoTime();
	private long lastFrameNanos = System.nanoTime();
	private int hoveredIndex = -1;

	public CompanionRadialOrdersScreen(CompanionUiSnapshot snapshot) {
		super(Component.translatable("screen.soulmate.radial.title"));
		this.snapshot = snapshot;
		this.actions = CompanionRadialActionRegistry.all();
		this.hoverLerp = new float[this.actions.size()];
	}

	public void confirmSelectionAndClose() {
		int chosen = hoveredIndex;
		onClose();
		if (chosen >= 0 && chosen < actions.size()) {
			actions.get(chosen).onSelect().accept(snapshot);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 1) {
			onClose();
			return true;
		}
		if (event.button() == 0 && hoveredIndex >= 0 && hoveredIndex < actions.size()) {
			confirmSelectionAndClose();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000.0f));
		lastFrameNanos = now;

		float openT = SoulMateTheme.easeOutCubic((now - openStartNanos) / (float) OPEN_ANIM_NANOS);
		int cx = this.width / 2;
		int cy = this.height / 2;

		// Soft translucent vignette
		g.fill(0, 0, this.width, this.height, SoulMateTheme.withAlpha(0x66080C12, openT));

		// Determine hovered sector by polar angle from center
		hoveredIndex = -1;
		int count = actions.size();
		if (count > 0) {
			double dx = mouseX - cx;
			double dy = mouseY - cy;
			if (dx * dx + dy * dy >= INNER_DEADZONE_SQ) {
				double angle = Math.atan2(dy, dx) + Math.PI / 2.0; // 0 = top
				if (angle < 0.0) {
					angle += Math.PI * 2.0;
				}
				double sector = (Math.PI * 2.0) / count;
				hoveredIndex = (int) Math.floor(((angle + sector * 0.5) % (Math.PI * 2.0)) / sector);
				hoveredIndex = Math.max(0, Math.min(count - 1, hoveredIndex));
			}
		}

		// Central hub
		int hubW = 92;
		int hubH = 44;
		SoulMateTheme.drawFramedPanel(
				g, cx - hubW / 2, cy - hubH / 2, hubW, hubH,
				SoulMateTheme.withAlpha(SoulMateTheme.PANEL_BG, openT),
				hoveredIndex >= 0 ? SoulMateTheme.GOLD : SoulMateTheme.ACCENT_CYAN, true);
		g.centeredText(this.font, snapshot.profile().name(), cx, cy - 13, SoulMateTheme.TEXT_PRIMARY);
		g.centeredText(this.font, snapshot.stanceName().toUpperCase(), cx, cy - 2, SoulMateTheme.GOLD_BRIGHT);
		g.centeredText(this.font, Component.translatable("screen.soulmate.radial.hint_short"), cx, cy + 10, SoulMateTheme.TEXT_MUTED);

		// Smoothly animated radial sector cards
		float smoothFactor = 1.0f - (float) Math.exp(-16.0 * dt);
		for (int i = 0; i < count; i++) {
			float target = (i == hoveredIndex) ? 1.0f : 0.0f;
			hoverLerp[i] = SoulMateTheme.lerp(hoverLerp[i], target, smoothFactor);

			double theta = -Math.PI / 2.0 + (Math.PI * 2.0 * i) / count;
			float radius = RING_RADIUS * (0.45f + 0.55f * openT) + hoverLerp[i] * 7.0f;
			int sx = cx + (int) Math.round(Math.cos(theta) * radius) - CARD_W / 2;
			int sy = cy + (int) Math.round(Math.sin(theta) * radius) - CARD_H / 2;

			var action = actions.get(i);
			boolean hot = i == hoveredIndex;
			int border = hot ? SoulMateTheme.GOLD_BRIGHT : SoulMateTheme.BORDER_SLATE;
			int bg = hot ? 0xF52A3545 : SoulMateTheme.CARD_BG;
			SoulMateTheme.drawFramedPanel(g, sx, sy, CARD_W, CARD_H, SoulMateTheme.withAlpha(bg, openT), border, hot);

			// Pixel-art item icon + localized label
			g.fakeItem(action.icon(), sx + 6, sy + 9);
			String text = action.labelProvider().apply(snapshot).getString();
			String clipped = this.font.plainSubstrByWidth(text, CARD_W - 28);
			g.text(this.font, clipped, sx + 26, sy + 13, hot ? SoulMateTheme.GOLD_BRIGHT : SoulMateTheme.TEXT_PRIMARY, false);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
