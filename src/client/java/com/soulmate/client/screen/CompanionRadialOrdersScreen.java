package com.soulmate.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.soulmate.client.SoulMateClientMod;
import com.soulmate.client.ui.CompanionRadialActionRegistry;
import com.soulmate.client.ui.CompanionUiFormatters;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Spacious, two-pass segmented Dark Deepslate + Warm Gold Radial Orders Wheel (keybind [G]).
 * Pass 1 draws all annular wedges; Pass 2 draws all icons and 2-line wrapped labels cleanly on top.
 */
public final class CompanionRadialOrdersScreen extends Screen {
	private static final long OPEN_ANIM_NANOS = 165_000_000L;
	private static final int SUB_SEGMENTS = 8;

	private static final int PAGE_SIZE = 8;

	private final CompanionUiSnapshot snapshot;
	private CompanionRadialActionRegistry.RadialCategory activeCategory = CompanionRadialActionRegistry.RadialCategory.ORDERS;
	private int page = 0;
	private List<CompanionRadialActionRegistry.RadialAction> actions = List.of();
	private float[] hoverLerp = new float[0];
	private final long openStartNanos = System.nanoTime();
	private long lastFrameNanos = System.nanoTime();
	private int hoveredIndex = -1;

	public CompanionRadialOrdersScreen(CompanionUiSnapshot snapshot) {
		super(Component.translatable("screen.soulmate.radial.title"));
		this.snapshot = snapshot;
		refreshPageActions();
	}

	private void refreshPageActions() {
		List<CompanionRadialActionRegistry.RadialAction> allInCat = CompanionRadialActionRegistry.byCategory(activeCategory);
		int totalPages = Math.max(1, (allInCat.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (page >= totalPages) {
			page = 0;
		}
		int start = page * PAGE_SIZE;
		int end = Math.min(allInCat.size(), start + PAGE_SIZE);
		this.actions = allInCat.subList(start, end);
		this.hoverLerp = new float[this.actions.size()];
		this.hoveredIndex = -1;
	}

	private void toggleCategory() {
		this.activeCategory = this.activeCategory.toggle();
		this.page = 0;
		refreshPageActions();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_TAB) {
			toggleCategory();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (Math.abs(scrollY) > 0.01) {
			toggleCategory();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	public void confirmSelectionAndClose() {
		int chosen = hoveredIndex;
		onClose();
		if (chosen >= 0 && chosen < actions.size()) {
			actions.get(chosen).onSelect().accept(snapshot);
		}
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		var radialKey = SoulMateClientMod.radialOrdersKey();
		if (radialKey != null && radialKey.matches(event)) {
			confirmSelectionAndClose();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 1) {
			toggleCategory();
			return true;
		}
		if (event.button() == 0) {
			if (hoveredIndex >= 0 && hoveredIndex < actions.size()) {
				confirmSelectionAndClose();
				return true;
			}
			// Clicking the central hub toggles Orders <-> Actions
			toggleCategory();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000.0f));
		lastFrameNanos = now;

		float rawT = Math.min(1.0f, (now - openStartNanos) / (float) OPEN_ANIM_NANOS);
		float alphaT = SoulMateTheme.easeOutCubic(rawT);
		float bloomT = SoulMateTheme.easeOutBack(rawT);
		int cx = this.width / 2;
		int cy = this.height / 2;

		// Spacious responsive wheel radius (132px on 1080p+, gracefully scales down on 854x480)
		float baseOuterR = Math.min(134.0f, Math.max(96.0f, (this.height - 46) * 0.45f));
		float baseInnerR = baseOuterR * 0.43f;
		float deadzoneSq = (baseInnerR * 0.85f) * (baseInnerR * 0.85f);

		g.fill(0, 0, this.width, this.height, SoulMateTheme.withAlpha(0x66080C12, alphaT));

		int count = actions.size();
		hoveredIndex = -1;
		if (count > 0) {
			double dx = mouseX - cx;
			double dy = mouseY - cy;
			if (dx * dx + dy * dy >= deadzoneSq) {
				double angle = Math.atan2(dy, dx) + Math.PI / 2.0; // 0 = top
				if (angle < 0.0) {
					angle += Math.PI * 2.0;
				}
				double sector = (Math.PI * 2.0) / count;
				hoveredIndex = (int) Math.floor(((angle + sector * 0.5) % (Math.PI * 2.0)) / sector);
				hoveredIndex = Math.max(0, Math.min(count - 1, hoveredIndex));
			}
		}

		float smoothFactor = 1.0f - (float) Math.exp(-16.0 * dt);
		float scale = 0.55f + 0.45f * bloomT;
		double sectorSpan = count > 0 ? (Math.PI * 2.0) / count : Math.PI * 2.0;
		double gapRad = 0.04;
		double usableSpan = Math.max(0.12, sectorSpan - gapRad);

		// PASS 1: Draw all annular ring wedges first (so later wedges NEVER paint over earlier labels)
		for (int i = 0; i < count; i++) {
			float target = (i == hoveredIndex) ? 1.0f : 0.0f;
			hoverLerp[i] = SoulMateTheme.lerp(hoverLerp[i], target, smoothFactor);

			var action = actions.get(i);
			float rIn = baseInnerR * scale;
			float rOut = baseOuterR * scale + hoverLerp[i] * 8.0f;
			double centerAngle = sectorSpan * i;

			int innerBg = SoulMateTheme.withAlpha(
					SoulMateTheme.lerpColor(0xE01A222D, 0xF52D3847, hoverLerp[i]), alphaT);
			int outerBg = SoulMateTheme.withAlpha(
					SoulMateTheme.lerpColor(0xEB222B38, 0xF73B3221, hoverLerp[i]), alphaT);
			int rimColor = SoulMateTheme.withAlpha(
					SoulMateTheme.lerpColor(SoulMateTheme.BORDER_SLATE, SoulMateTheme.GOLD_BRIGHT, hoverLerp[i]), alphaT);
			int accentBand = SoulMateTheme.withAlpha(
					SoulMateTheme.lerpColor(action.accentColor(), SoulMateTheme.GOLD_BRIGHT, hoverLerp[i] * 0.5f), alphaT);
			int innerTrim = SoulMateTheme.withAlpha(
					SoulMateTheme.lerpColor(SoulMateTheme.GOLD_DARK, SoulMateTheme.GOLD, hoverLerp[i]), alphaT);

			double subSpan = usableSpan / SUB_SEGMENTS;
			int halfW = Math.max(3, (int) Math.ceil(rOut * Math.tan(subSpan * 0.52)) + 1);
			int rInInt = Math.round(rIn);
			int rOutInt = Math.round(rOut);

			for (int s = 0; s < SUB_SEGMENTS; s++) {
				double subAngle = centerAngle - usableSpan * 0.5 + subSpan * (s + 0.5);
				g.pose().pushMatrix();
				g.pose().translate(cx, cy);
				g.pose().rotate((float) subAngle);
				g.fillGradient(-halfW, -rOutInt, halfW, -rInInt, outerBg, innerBg);
				g.fill(-halfW, -rOutInt, halfW, -rOutInt + 2, rimColor);
				g.fill(-halfW, -rOutInt + 2, halfW, -rOutInt + 4, accentBand);
				g.fill(-halfW, -rInInt - 1, halfW, -rInInt, innerTrim);
				g.pose().popMatrix();
			}
		}

		// PASS 2: Draw all icons and crisp 2-line wrapped labels cleanly on top of all wedges
		int maxLabelW = Math.round(baseOuterR * 0.56f);
		for (int i = 0; i < count; i++) {
			var action = actions.get(i);
			float rIn = baseInnerR * scale;
			float rOut = baseOuterR * scale + hoverLerp[i] * 8.0f;
			double centerAngle = sectorSpan * i;
			double midR = (rIn + rOut) * 0.52;

			float iconX = cx + (float) (Math.sin(centerAngle) * midR);
			float iconY = cy - (float) (Math.cos(centerAngle) * midR);
			float iconScale = 1.0f + 0.14f * hoverLerp[i];

			g.pose().pushMatrix();
			g.pose().translate(iconX, iconY - 7.0f);
			g.pose().scale(iconScale, iconScale);
			g.fakeItem(action.iconSupplier().get(), -8, -8);
			g.pose().popMatrix();

			String fullText = action.labelProvider().apply(snapshot).getString();
			int labelColor = SoulMateTheme.withAlpha(
					hoverLerp[i] > 0.35f ? SoulMateTheme.GOLD_BRIGHT : SoulMateTheme.TEXT_PRIMARY, alphaT);
			drawWrappedCenteredLabel(g, fullText, iconX, iconY + 4.0f, maxLabelW, labelColor);
		}

		// Central Hub (cleanly sized inside baseInnerR)
		int hubW = Math.min(96, Math.max(76, Math.round(baseInnerR * 1.65f)));
		int hubH = 44;
		SoulMateTheme.drawFramedPanel(
				g, cx - hubW / 2, cy - hubH / 2, hubW, hubH,
				SoulMateTheme.withAlpha(SoulMateTheme.PANEL_BG, alphaT),
				hoveredIndex >= 0 ? SoulMateTheme.GOLD_BRIGHT : SoulMateTheme.GOLD_DARK, true);

		Component catLabel = Component.translatable(activeCategory.translationKey());
		if (hoveredIndex >= 0 && hoveredIndex < count) {
			String fullLabel = actions.get(hoveredIndex).labelProvider().apply(snapshot).getString();
			g.centeredText(this.font, catLabel, cx, cy - 15, SoulMateTheme.ACCENT_CYAN);
			drawWrappedCenteredLabel(g, fullLabel, cx, cy - 2, hubW - 8, SoulMateTheme.GOLD_BRIGHT);
		} else {
			g.centeredText(this.font, catLabel, cx, cy - 11, SoulMateTheme.GOLD_BRIGHT);
			g.centeredText(this.font, Component.translatable("screen.soulmate.radial.switch_cat"), cx, cy + 2, SoulMateTheme.TEXT_SECONDARY);
		}

		// Bottom hint below the ring
		int totalInCat = CompanionRadialActionRegistry.byCategory(activeCategory).size();
		int totalPages = Math.max(1, (totalInCat + PAGE_SIZE - 1) / PAGE_SIZE);
		Component bottomHint = totalPages > 1
				? Component.translatable("screen.soulmate.radial.hint_paged", page + 1, totalPages)
				: Component.translatable("screen.soulmate.radial.hint_categorized");
		g.centeredText(this.font, bottomHint,
				cx, cy + Math.round(baseOuterR) + 14, SoulMateTheme.withAlpha(SoulMateTheme.TEXT_SECONDARY, alphaT));
	}

	private void drawWrappedCenteredLabel(
			GuiGraphicsExtractor g, String text, float centerX, float topY, int maxWidth, int color) {
		if (this.font.width(text) <= maxWidth) {
			g.pose().pushMatrix();
			g.pose().translate(centerX, topY);
			g.pose().scale(0.88f, 0.88f);
			g.centeredText(this.font, text, 0, 0, color);
			g.pose().popMatrix();
			return;
		}
		int space = text.lastIndexOf(' ', Math.min(text.length() - 1, text.length() / 2 + 4));
		String line1;
		String line2;
		if (space > 0 && space < text.length() - 1) {
			line1 = text.substring(0, space).trim();
			line2 = text.substring(space + 1).trim();
		} else {
			line1 = this.font.plainSubstrByWidth(text, maxWidth);
			line2 = text.substring(line1.length()).trim();
		}
		line1 = this.font.plainSubstrByWidth(line1, maxWidth + 10);
		line2 = this.font.plainSubstrByWidth(line2, maxWidth + 10);

		g.pose().pushMatrix();
		g.pose().translate(centerX, topY);
		g.pose().scale(0.84f, 0.84f);
		g.centeredText(this.font, line1, 0, 0, color);
		if (!line2.isEmpty()) {
			g.centeredText(this.font, line2, 0, 9, color);
		}
		g.pose().popMatrix();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
