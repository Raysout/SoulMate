package com.soulmate.client.ui.tabs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.reaction.ReactionHistoryMemory;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiFormatters;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.core.progression.ProgressionAndHomeService;
import com.soulmate.network.CompanionUiSnapshot;
import com.soulmate.network.ManageHomeC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.ToggleReactionQuietC2SPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Brain v3 &amp; Memory v3/v4 Journal Tab with 3 interactive sub-pills:
 * {@code [ Home & Cozy ]} | {@code [ Progress ]} | {@code [ Memory ]}.
 */
public final class JournalUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("journal");
	private static final String SUBTAB_DRAFT_KEY = "journal.subtab";
	private static final String REACTION_FILTER_KEY = "journal.reaction_filter";
	private static final String SUB_HOME = "home";
	private static final String SUB_PROGRESS = "progress";
	private static final String SUB_MEMORY = "memory";
	private static final String SUB_REACTIONS = "reactions";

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

	private static String activeSubTab(CompanionUiContext ctx) {
		return ctx.draftValues().getOrDefault(SUBTAB_DRAFT_KEY, SUB_HOME);
	}

	@Override
	public void buildWidgets(CompanionUiContext ctx, int x, int y, int w, int h) {
		String active = activeSubTab(ctx);
		int gap = 4;
		int pillW = (w - gap * 3) / 4;
		int pillH = 18;
		ctx.addWidget(new SoulMateButton(
				x, y, pillW, pillH,
				Component.translatable("screen.soulmate.journal.subtab.home"),
				SUB_HOME.equals(active) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
				btn -> {
					ctx.draftValues().put(SUBTAB_DRAFT_KEY, SUB_HOME);
					ctx.requestRebuild();
				}));
		ctx.addWidget(new SoulMateButton(
				x + (pillW + gap), y, pillW, pillH,
				Component.translatable("screen.soulmate.journal.subtab.progress"),
				SUB_PROGRESS.equals(active) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
				btn -> {
					ctx.draftValues().put(SUBTAB_DRAFT_KEY, SUB_PROGRESS);
					ctx.requestRebuild();
				}));
		ctx.addWidget(new SoulMateButton(
				x + (pillW + gap) * 2, y, pillW, pillH,
				Component.translatable("screen.soulmate.journal.subtab.memory"),
				SUB_MEMORY.equals(active) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
				btn -> {
					ctx.draftValues().put(SUBTAB_DRAFT_KEY, SUB_MEMORY);
					ctx.requestRebuild();
				}));
		ctx.addWidget(new SoulMateButton(
				x + (pillW + gap) * 3, y, w - (pillW + gap) * 3, pillH,
				Component.translatable("screen.soulmate.journal.subtab.reactions"),
				SUB_REACTIONS.equals(active) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
				btn -> {
					ctx.draftValues().put(SUBTAB_DRAFT_KEY, SUB_REACTIONS);
					ctx.requestRebuild();
				}));

		int bodyY = y + pillH + 6;
		int bodyH = h - pillH - 6;

		if (SUB_HOME.equals(active)) {
			int halfW = (w - 8) / 2;
			int rightX = x + halfW + 8;
			int btnW = (halfW - 22) / 2;
			int btnY = bodyY + bodyH - 26;
			ctx.addWidget(new SoulMateButton(
					rightX + 8, btnY, btnW, 18,
					Component.translatable("screen.soulmate.home.goto"),
					SoulMateButton.Style.PRIMARY_GOLD,
					btn -> sendHomeAction(ManageHomeC2SPayload.ACTION_GOTO_HOME)));
			ctx.addWidget(new SoulMateButton(
					rightX + 14 + btnW, btnY, btnW, 18,
					Component.translatable("screen.soulmate.home.reset"),
					SoulMateButton.Style.DANGER,
					btn -> sendHomeAction(ManageHomeC2SPayload.ACTION_RESET_HOME)));
		} else if (SUB_MEMORY.equals(active)) {
			int halfW = (w - 8) / 2;
			int rightX = x + halfW + 8;
			List<String> waypoints = ctx.snapshot().waypoints();
			int limit = Math.min(5, waypoints.size());
			for (int i = 0; i < limit; i++) {
				String raw = waypoints.get(i);
				int sep = raw.indexOf('|');
				String wpName = sep > 0 ? raw.substring(0, sep) : raw;
				ctx.addWidget(new SoulMateButton(
						rightX + halfW - 46, bodyY + 22 + i * 22, 40, 17,
						Component.translatable("screen.soulmate.menu.go"),
						SoulMateButton.Style.SECONDARY,
						btn -> ctx.gotoWaypoint(wpName)));
			}
		} else if (SUB_REACTIONS.equals(active)) {
			String filter = ctx.draftValues().getOrDefault(REACTION_FILTER_KEY, "all");
			JsonObject rRoot = parseReactionsJson(ctx.snapshot());
			boolean quiet = rRoot != null && rRoot.has("quiet") && rRoot.get("quiet").getAsBoolean();
			int fx = x + 8;
			int fy = bodyY + 20;
			ctx.addWidget(new SoulMateButton(fx, fy, 42, 16,
					Component.translatable("screen.soulmate.reactions.filter.all"),
					"all".equals(filter) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> { ctx.draftValues().put(REACTION_FILTER_KEY, "all"); ctx.requestRebuild(); }));
			ctx.addWidget(new SoulMateButton(fx + 46, fy, 66, 16,
					Component.translatable("screen.soulmate.reactions.filter.env"),
					"environment".equals(filter) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> { ctx.draftValues().put(REACTION_FILTER_KEY, "environment"); ctx.requestRebuild(); }));
			ctx.addWidget(new SoulMateButton(fx + 116, fy, 68, 16,
					Component.translatable("screen.soulmate.reactions.filter.player"),
					"player".equals(filter) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> { ctx.draftValues().put(REACTION_FILTER_KEY, "player"); ctx.requestRebuild(); }));
			int qw = Math.min(114, w - 202);
			ctx.addWidget(new SoulMateButton(x + w - qw - 8, fy, qw, 16,
					Component.translatable(quiet ? "screen.soulmate.reactions.quiet_on" : "screen.soulmate.reactions.quiet_off"),
					quiet ? SoulMateButton.Style.DANGER : SoulMateButton.Style.SECONDARY,
					b -> {
						if (ClientPlayNetworking.canSend(ToggleReactionQuietC2SPayload.TYPE)) {
							ClientPlayNetworking.send(new ToggleReactionQuietC2SPayload(
									SoulMateNetworking.PROTOCOL_VERSION, !quiet));
						}
					}));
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
		int bodyY = y + 24;
		int bodyH = h - 24;
		String active = activeSubTab(ctx);
		if (SUB_HOME.equals(active)) {
			renderHomeSubTab(g, font, ctx.snapshot(), x, bodyY, w, bodyH);
		} else if (SUB_PROGRESS.equals(active)) {
			renderProgressSubTab(g, font, ctx.snapshot(), x, bodyY, w, bodyH);
		} else if (SUB_REACTIONS.equals(active)) {
			String filter = ctx.draftValues().getOrDefault(REACTION_FILTER_KEY, "all");
			renderReactionsSubTab(g, font, ctx.snapshot(), filter, x, bodyY, w, bodyH);
		} else {
			renderMemorySubTab(g, font, ctx.snapshot(), x, bodyY, w, bodyH);
		}
	}

	private static void renderReactionsSubTab(
			GuiGraphicsExtractor g, Font font, CompanionUiSnapshot s, String filter, int x, int y, int w, int h) {
		SoulMateTheme.drawFramedPanel(g, x, y, w, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.reactions.title"), x + 8, y + 6, SoulMateTheme.GOLD, false);

		JsonObject root = parseReactionsJson(s);
		List<JsonObject> filtered = new ArrayList<>();
		if (root != null && root.has("items") && root.get("items").isJsonArray()) {
			for (JsonElement el : root.getAsJsonArray("items")) {
				if (!el.isJsonObject()) {
					continue;
				}
				JsonObject o = el.getAsJsonObject();
				String dom = strProp(o, "dom", "environment");
				if ("all".equals(filter) || filter.equals(dom)) {
					filtered.add(o);
				}
			}
		}
		if (filtered.isEmpty()) {
			g.text(font, Component.translatable("screen.soulmate.reactions.empty"),
					x + 8, y + 44, SoulMateTheme.TEXT_MUTED, false);
			return;
		}
		int maxRows = Math.min(8, filtered.size());
		for (int i = 0; i < maxRows; i++) {
			JsonObject item = filtered.get(i);
			String dom = strProp(item, "dom", "environment");
			String key = strProp(item, "key", "");
			Component badge = Component.translatable("player".equals(dom)
					? "screen.soulmate.reactions.domain.player"
					: "screen.soulmate.reactions.domain.env");
			Component thought = Component.translatable(key);
			String line = badge.getString() + " " + thought.getString();
			g.text(font, font.plainSubstrByWidth(line, w - 16),
					x + 8, y + 42 + i * 13,
					"player".equals(dom) ? SoulMateTheme.ACCENT_CYAN : SoulMateTheme.TEXT_PRIMARY, false);
		}
	}

	private static JsonObject parseReactionsJson(CompanionUiSnapshot s) {
		String raw = s.extraSections().get(ReactionHistoryMemory.UI_SECTION_ID);
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			JsonElement el = JsonParser.parseString(raw);
			return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
		} catch (Exception ignored) {
			return null;
		}
	}

	private static void renderHomeSubTab(GuiGraphicsExtractor g, Font font, CompanionUiSnapshot s, int x, int y, int w, int h) {
		JsonObject root = parseProgressionHomeJson(s);
		JsonObject home = root != null && root.has("home") && root.get("home").isJsonObject()
				? root.getAsJsonObject("home") : new JsonObject();

		int halfW = (w - 8) / 2;
		int rightX = x + halfW + 8;

		// Left card: 6 Home Evidence Bars
		SoulMateTheme.drawFramedPanel(g, x, y, halfW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.home.evidence_title"), x + 8, y + 6, SoulMateTheme.GOLD, false);

		int roof = intProp(home, "roof", 0);
		int bed = intProp(home, "bed", 0);
		int chest = intProp(home, "chest", 0);
		int work = intProp(home, "work", 0);
		int cozy = intProp(home, "cozy", 0);
		int total = intProp(home, "total", 0);

		int barW = halfW - 18;
		int rowY = y + 22;
		drawEvidenceRow(g, font, x + 8, rowY, barW, "screen.soulmate.home.ev.roof", roof, 20, SoulMateTheme.ACCENT_CYAN);
		drawEvidenceRow(g, font, x + 8, rowY + 21, barW, "screen.soulmate.home.ev.bed", bed, 49, SoulMateTheme.GOLD_BRIGHT);
		drawEvidenceRow(g, font, x + 8, rowY + 42, barW, "screen.soulmate.home.ev.chest", chest, 16, SoulMateTheme.ACCENT_GREEN);
		drawEvidenceRow(g, font, x + 8, rowY + 63, barW, "screen.soulmate.home.ev.work", work, 12, SoulMateTheme.GOLD);
		drawEvidenceRow(g, font, x + 8, rowY + 84, barW, "screen.soulmate.home.ev.cozy", cozy, 10, 0xFFE88FB4);
		drawEvidenceRow(g, font, x + 8, rowY + 106, barW, "screen.soulmate.home.ev.total", total, 100,
				total >= 35 ? SoulMateTheme.ACCENT_GREEN : SoulMateTheme.ACCENT_RED);

		// Right card: Hysteresis Status, Active Home, Candidate & Controls
		SoulMateTheme.drawFramedPanel(g, rightX, y, halfW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.home.status_title"), rightX + 8, y + 6, SoulMateTheme.GOLD, false);

		String stateStr = strProp(home, "state", "searching");
		int streak = intProp(home, "streak", 0);
		int nights = intProp(home, "nights", 0);
		String dots = streak >= 2 ? "●●" : (streak == 1 ? "●○" : "○○");
		Component stateComp = Component.translatable("screen.soulmate.home.state." + stateStr);
		g.text(font, dots + " " + stateComp.getString(), rightX + 8, y + 24,
				"confirmed".equals(stateStr) ? SoulMateTheme.ACCENT_GREEN : SoulMateTheme.GOLD_BRIGHT, false);

		String pos = strProp(home, "pos", "");
		Component homeLine = pos.isEmpty()
				? Component.translatable("screen.soulmate.home.none")
				: Component.translatable("screen.soulmate.home.coords", pos);
		g.text(font, font.plainSubstrByWidth(homeLine.getString(), halfW - 16),
				rightX + 8, y + 42, SoulMateTheme.TEXT_PRIMARY, false);

		g.text(font, Component.translatable("screen.soulmate.home.nights", nights),
				rightX + 8, y + 58, SoulMateTheme.TEXT_SECONDARY, false);

		String cand = strProp(home, "cand", "");
		if (!cand.isEmpty()) {
			int candNights = intProp(home, "candNights", 0);
			g.text(font, font.plainSubstrByWidth(
					Component.translatable("screen.soulmate.home.candidate", cand, candNights).getString(), halfW - 16),
					rightX + 8, y + 76, SoulMateTheme.ACCENT_CYAN, false);
		}
	}

	private static void drawEvidenceRow(
			GuiGraphicsExtractor g, Font font, int x, int y, int barW,
			String labelKey, int value, int max, int color) {
		Component label = Component.translatable(labelKey);
		String score = value + "/" + max;
		g.text(font, label, x, y, SoulMateTheme.TEXT_PRIMARY, false);
		g.text(font, score, x + barW - font.width(score), y, SoulMateTheme.TEXT_SECONDARY, false);
		float frac = max > 0 ? Math.clamp((float) value / max, 0.0f, 1.0f) : 0.0f;
		SoulMateTheme.drawProgressBar(g, x, y + 10, barW, 5, frac, color);
	}

	private static void renderProgressSubTab(GuiGraphicsExtractor g, Font font, CompanionUiSnapshot s, int x, int y, int w, int h) {
		SoulMateTheme.drawFramedPanel(g, x, y, w, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.progress.title"), x + 8, y + 6, SoulMateTheme.GOLD, false);

		JsonObject root = parseProgressionHomeJson(s);
		List<JsonObject> branches = new ArrayList<>();
		if (root != null && root.has("branches") && root.get("branches").isJsonArray()) {
			JsonArray arr = root.getAsJsonArray("branches");
			for (JsonElement el : arr) {
				if (el.isJsonObject()) {
					branches.add(el.getAsJsonObject());
				}
			}
		}
		if (branches.isEmpty()) {
			g.text(font, Component.translatable("screen.soulmate.progress.empty"), x + 8, y + 26, SoulMateTheme.TEXT_MUTED, false);
			return;
		}

		int cols = 2;
		int colW = (w - 24) / cols;
		int rowH = 30;
		for (int i = 0; i < Math.min(8, branches.size()); i++) {
			JsonObject b = branches.get(i);
			int col = i % cols;
			int row = i / cols;
			int cx = x + 8 + col * (colW + 8);
			int cy = y + 22 + row * rowH;

			String rawId = strProp(b, "id", "soulmate:lumberjack");
			Identifier bid = Identifier.tryParse(rawId);
			Component name = bid != null
					? Component.translatable("branch." + bid.getNamespace() + "." + bid.getPath() + ".name")
					: Component.literal(rawId);
			int lv = intProp(b, "lv", 0);
			int xp = intProp(b, "xp", 0);
			int next = intProp(b, "next", 40);
			boolean unlocked = b.has("ok") && b.get("ok").getAsBoolean();

			String lvText = unlocked
					? Component.translatable("screen.soulmate.progress.level", lv).getString()
					: Component.translatable("screen.soulmate.progress.observing").getString();
			g.text(font, font.plainSubstrByWidth(name.getString(), colW - font.width(lvText) - 4),
					cx, cy, unlocked ? SoulMateTheme.TEXT_PRIMARY : SoulMateTheme.TEXT_MUTED, false);
			g.text(font, lvText, cx + colW - font.width(lvText), cy,
					unlocked ? SoulMateTheme.GOLD_BRIGHT : SoulMateTheme.ACCENT_CYAN, false);

			float frac = next <= 0 ? 1.0f : Math.clamp((float) xp / next, 0.0f, 1.0f);
			SoulMateTheme.drawProgressBar(g, cx, cy + 11, colW, 5, frac,
					unlocked ? SoulMateTheme.ACCENT_GREEN : SoulMateTheme.ACCENT_CYAN);
			String xpStr = next <= 0 ? "MAX" : (xp + " / " + next + " XP");
			g.text(font, xpStr, cx, cy + 18, SoulMateTheme.TEXT_MUTED, false);
		}
	}

	private static void renderMemorySubTab(GuiGraphicsExtractor g, Font font, CompanionUiSnapshot s, int x, int y, int w, int h) {
		boolean female = CompanionUiFormatters.isFemale(s.profile());
		int halfW = (w - 8) / 2;
		int rightX = x + halfW + 8;

		SoulMateTheme.drawFramedPanel(g, x, y, halfW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.journal.facts"), x + 8, y + 6, SoulMateTheme.GOLD, false);
		g.text(font, Component.translatable("screen.soulmate.journal.milestones",
				s.milestonesCount(), CompanionUiFormatters.bondTier(s.bondTier(), female)),
				x + 8, y + 20, SoulMateTheme.TEXT_SECONDARY, false);

		List<String> facts = s.topFacts();
		if (facts.isEmpty()) {
			g.text(font, Component.translatable("screen.soulmate.journal.no_facts"),
					x + 8, y + 38, SoulMateTheme.TEXT_MUTED, false);
		} else {
			int limit = Math.min(7, facts.size());
			for (int i = 0; i < limit; i++) {
				Component formatted = CompanionUiFormatters.formatFact(facts.get(i), female);
				g.text(font, font.plainSubstrByWidth("• " + formatted.getString(), halfW - 16),
						x + 8, y + 36 + i * 14, SoulMateTheme.TEXT_PRIMARY, false);
			}
		}

		SoulMateTheme.drawFramedPanel(g, rightX, y, halfW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.journal.waypoints"), rightX + 8, y + 6, SoulMateTheme.GOLD, false);

		List<String> waypoints = s.waypoints();
		if (waypoints.isEmpty()) {
			g.text(font, Component.translatable("screen.soulmate.overview.no_waypoints"),
					rightX + 8, y + 26, SoulMateTheme.TEXT_MUTED, false);
		} else {
			int limit = Math.min(5, waypoints.size());
			for (int i = 0; i < limit; i++) {
				String raw = waypoints.get(i);
				int sep = raw.indexOf('|');
				String wpName = sep > 0 ? raw.substring(0, sep) : raw;
				String coords = sep > 0 ? " (" + raw.substring(sep + 1) + ")" : "";
				String display = CompanionUiFormatters.waypointDisplayName(wpName).getString() + coords;
				g.text(font, font.plainSubstrByWidth(display, halfW - 58),
						rightX + 8, y + 26 + i * 22, SoulMateTheme.TEXT_PRIMARY, false);
			}
		}

		g.text(font, Component.translatable("screen.soulmate.overview.world_stats", s.chestsCount(), s.dangerZonesCount()),
				rightX + 8, y + h - 15, SoulMateTheme.TEXT_MUTED, false);
	}

	private static void sendHomeAction(String action) {
		if (ClientPlayNetworking.canSend(ManageHomeC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new ManageHomeC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, action));
		}
	}

	private static JsonObject parseProgressionHomeJson(CompanionUiSnapshot s) {
		String raw = s.extraSections().get(ProgressionAndHomeService.UI_SECTION_ID);
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			JsonElement el = JsonParser.parseString(raw);
			return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
		} catch (Exception ignored) {
			return null;
		}
	}

	private static int intProp(JsonObject o, String key, int def) {
		return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsInt() : def;
	}

	private static String strProp(JsonObject o, String key, String def) {
		return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : def;
	}
}
