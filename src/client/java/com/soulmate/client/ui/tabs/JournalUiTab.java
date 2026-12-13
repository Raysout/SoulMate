package com.soulmate.client.ui.tabs;

import com.soulmate.SoulMateMod;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Memory v3 Journal Tab ("Журнал памяти"): surfaces Semantic Facts, Milestones, Waypoints, and World Knowledge.
 */
public final class JournalUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("journal");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 20;
	}

	@Override
	public Component title() {
		return Component.translatable("screen.soulmate.tab.journal");
	}

	@Override
	public void buildWidgets(CompanionUiContext ctx, int x, int y, int w, int h) {
		int halfW = (w - 8) / 2;
		int rightX = x + halfW + 8;
		List<String> waypoints = ctx.snapshot().waypoints();
		int limit = Math.min(6, waypoints.size());
		for (int i = 0; i < limit; i++) {
			String raw = waypoints.get(i);
			int sep = raw.indexOf('|');
			String wpName = sep > 0 ? raw.substring(0, sep) : raw;
			ctx.addWidget(Button.builder(
							Component.translatable("screen.soulmate.menu.go"),
							btn -> ctx.gotoWaypoint(wpName))
					.bounds(rightX + halfW - 46, y + 24 + i * 22, 40, 18)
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
		CompanionUiSnapshot s = ctx.snapshot();
		int halfW = (w - 8) / 2;
		int rightX = x + halfW + 8;

		// Left panel: Semantic Facts & Relationship History
		SoulMateTheme.drawFramedPanel(g, x, y, halfW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.journal.facts"), x + 8, y + 6, SoulMateTheme.GOLD, false);
		g.text(font, Component.translatable("screen.soulmate.journal.milestones", s.milestonesCount(), s.bondTier()),
				x + 8, y + 20, SoulMateTheme.TEXT_SECONDARY, false);

		List<String> facts = s.topFacts();
		if (facts.isEmpty()) {
			g.text(font, Component.translatable("screen.soulmate.journal.no_facts"),
					x + 8, y + 38, SoulMateTheme.TEXT_MUTED, false);
		} else {
			int limit = Math.min(8, facts.size());
			for (int i = 0; i < limit; i++) {
				g.text(font, font.plainSubstrByWidth("• " + facts.get(i), halfW - 16),
						x + 8, y + 36 + i * 14, SoulMateTheme.TEXT_PRIMARY, false);
			}
		}

		// Right panel: Waypoints & Spatial Memory
		SoulMateTheme.drawFramedPanel(g, rightX, y, halfW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.journal.waypoints"), rightX + 8, y + 6, SoulMateTheme.GOLD, false);

		List<String> waypoints = s.waypoints();
		if (waypoints.isEmpty()) {
			g.text(font, Component.translatable("screen.soulmate.overview.no_waypoints"),
					rightX + 8, y + 26, SoulMateTheme.TEXT_MUTED, false);
		} else {
			int limit = Math.min(6, waypoints.size());
			for (int i = 0; i < limit; i++) {
				String raw = waypoints.get(i);
				String display = raw.replace('|', ' ');
				g.text(font, font.plainSubstrByWidth(display, halfW - 60),
						rightX + 8, y + 29 + i * 22, SoulMateTheme.TEXT_PRIMARY, false);
			}
		}

		g.text(font, Component.translatable("screen.soulmate.overview.world_stats", s.chestsCount(), s.dangerZonesCount()),
				rightX + 8, y + h - 16, SoulMateTheme.TEXT_MUTED, false);
	}
}
