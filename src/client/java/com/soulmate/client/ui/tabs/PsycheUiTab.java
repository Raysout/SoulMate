package com.soulmate.client.ui.tabs;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.api.mind.emotion.CharacterAxes;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.api.mind.emotion.OrderRefusalReason;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.network.SaveCharacterAxesC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Map;

/**
 * Stage 12 "Psyche" (Душа) UI Tab displaying all 12 continuous emotions with hover cause/cure hints,
 * 4 bipolar character axes with interactive presets, active dialogue tone, burnout gauge, and refusal status.
 */
public final class PsycheUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("psyche");

	private record PsycheView(
			EmotionType dominant,
			String toneKey,
			int burnoutPct,
			OrderRefusalReason refusal,
			CharacterAxes axes,
			Map<EmotionType, Integer> emotionsPct) {
		static final PsycheView DEFAULT = new PsycheView(
				EmotionType.JOY, "gentle", 0, OrderRefusalReason.NONE, CharacterAxes.BALANCED, Map.of());
	}

	private String cachedRaw = "";
	private PsycheView cachedView = PsycheView.DEFAULT;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 15;
	}

	@Override
	public Component title() {
		return Component.translatable("screen.soulmate.tab.psyche");
	}

	private PsycheView resolveView(CompanionUiContext ctx) {
		String raw = ctx.snapshot().extraSections().getOrDefault(EmotionPersonalityMemory.UI_SECTION_ID, "");
		if (!raw.equals(cachedRaw)) {
			cachedRaw = raw;
			cachedView = parse(raw);
		}
		return cachedView;
	}

	@Override
	public void buildWidgets(CompanionUiContext ctx, int x, int y, int w, int h) {
		int leftW = Math.round(w * 0.44f);
		int btnY = y + h - 40;
		int gap = 3;
		int btnW = (leftW - 12 - gap) / 2;

		CharacterAxes[] presets = {
				CharacterAxes.KIND_CARING,
				CharacterAxes.FIERCE_BRAVE,
				CharacterAxes.SHY_CURIOUS,
				CharacterAxes.ENERGETIC_HELPER
		};
		String[] keys = {
				"screen.soulmate.psyche.preset.kind",
				"screen.soulmate.psyche.preset.fierce",
				"screen.soulmate.psyche.preset.shy",
				"screen.soulmate.psyche.preset.energetic"
		};

		for (int i = 0; i < 4; i++) {
			int col = i % 2;
			int row = i / 2;
			int bx = x + 6 + col * (btnW + gap);
			int by = btnY + row * 18;
			CharacterAxes preset = presets[i];
			ctx.addWidget(new SoulMateButton(
					bx, by, btnW, 16,
					Component.translatable(keys[i]),
					SoulMateButton.Style.SECONDARY,
					b -> sendAxes(preset)));
		}
	}

	private static void sendAxes(CharacterAxes axes) {
		if (ClientPlayNetworking.canSend(SaveCharacterAxesC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new SaveCharacterAxesC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					axes.kindness(), axes.courage(), axes.sociability(), axes.diligence()));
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
		PsycheView view = resolveView(ctx);
		int gap = 6;
		int leftW = Math.round(w * 0.44f);
		int rightX = x + leftW + gap;
		int rightW = w - leftW - gap;

		// === LEFT PANEL: CHARACTER AXES, TONE, BURNOUT & PRESETS ===
		SoulMateTheme.drawFramedPanel(g, x, y, leftW, h, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.psyche.axes_title"), x + 6, y + 5, SoulMateTheme.GOLD_BRIGHT, false);

		Component toneComp = Component.translatable("tone.soulmate." + view.toneKey);
		int toneW = Math.min(leftW / 2, font.width(toneComp) + 8);
		SoulMateTheme.drawChip(g, font, toneComp, x + leftW - toneW - 6, y + 3, toneW, SoulMateTheme.GOLD);

		int ay = y + 19;
		drawBipolarAxis(g, font, x + 6, ay, leftW - 12,
				Component.translatable("screen.soulmate.psyche.axis.kindness"), view.axes.kindness(), SoulMateTheme.ACCENT_GREEN);
		ay += 21;
		drawBipolarAxis(g, font, x + 6, ay, leftW - 12,
				Component.translatable("screen.soulmate.psyche.axis.courage"), view.axes.courage(), SoulMateTheme.GOLD_BRIGHT);
		ay += 21;
		drawBipolarAxis(g, font, x + 6, ay, leftW - 12,
				Component.translatable("screen.soulmate.psyche.axis.sociability"), view.axes.sociability(), SoulMateTheme.ACCENT_CYAN);
		ay += 21;
		drawBipolarAxis(g, font, x + 6, ay, leftW - 12,
				Component.translatable("screen.soulmate.psyche.axis.diligence"), view.axes.diligence(), SoulMateTheme.GOLD);

		// Burnout bar + refusal status
		int burnY = ay + 22;
		g.text(font, Component.translatable("screen.soulmate.psyche.burnout", view.burnoutPct + "%"),
				x + 6, burnY, view.burnoutPct >= 70 ? SoulMateTheme.ACCENT_RED : SoulMateTheme.TEXT_SECONDARY, false);
		SoulMateTheme.drawProgressBar(g, x + 6, burnY + 9, leftW - 12, 4, view.burnoutPct / 100.0f,
				view.burnoutPct >= 70 ? SoulMateTheme.ACCENT_RED : SoulMateTheme.GOLD);

		if (view.refusal.isRefused()) {
			String refStr = font.plainSubstrByWidth(Component.translatable(view.refusal.translationKey()).getString(), leftW - 12);
			g.text(font, refStr, x + 6, burnY + 16, SoulMateTheme.ACCENT_RED, false);
		}

		// === RIGHT PANEL: 12 EMOTIONS GRID (2x6) + HOVER CAUSE/CURE FOOTER ===
		int footerH = 18;
		int gridH = h - footerH - 4;
		SoulMateTheme.drawFramedPanel(g, rightX, y, rightW, gridH, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
		g.text(font, Component.translatable("screen.soulmate.psyche.emotions_title"), rightX + 6, y + 5, SoulMateTheme.GOLD_BRIGHT, false);

		EmotionType[] all = EmotionType.values();
		int cols = 2;
		int cellGap = 6;
		int cellW = (rightW - 12 - cellGap) / cols;
		int cellH = Math.max(18, (gridH - 22) / 6);
		EmotionType hovered = null;

		for (int i = 0; i < all.length; i++) {
			EmotionType em = all[i];
			int col = i % cols;
			int row = i / cols;
			int cx = rightX + 6 + col * (cellW + cellGap);
			int cy = y + 18 + row * cellH;
			if (mouseX >= cx && mouseX < cx + cellW && mouseY >= cy && mouseY < cy + cellH) {
				hovered = em;
				g.fill(cx - 2, cy - 1, cx + cellW + 2, cy + cellH - 2, 0x33F5C84C);
			}
			int pct = view.emotionsPct.getOrDefault(em, 0);
			String label = font.plainSubstrByWidth(Component.translatable(em.translationKey()).getString(), cellW - 26);
			int labelColor = em == view.dominant ? SoulMateTheme.GOLD_BRIGHT : SoulMateTheme.TEXT_PRIMARY;
			g.text(font, label, cx, cy, labelColor, false);
			String pctStr = pct + "%";
			g.text(font, pctStr, cx + cellW - font.width(pctStr), cy, SoulMateTheme.TEXT_SECONDARY, false);
			SoulMateTheme.drawProgressBar(g, cx, cy + 9, cellW, 4, (pct / 100.0f) * anim, em.accentRgb());
		}

		int footerY = y + h - footerH;
		SoulMateTheme.drawFramedPanel(g, rightX, footerY, rightW, footerH, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);
		Component hint = hovered != null
				? Component.translatable(hovered.hintKey())
				: Component.translatable("screen.soulmate.psyche.hint");
		g.text(font, font.plainSubstrByWidth(hint.getString(), rightW - 10),
				rightX + 5, footerY + 5, SoulMateTheme.TEXT_SECONDARY, false);
	}

	private static void drawBipolarAxis(
			GuiGraphicsExtractor g, Font font, int x, int y, int w, Component label, float value, int accent) {
		g.text(font, font.plainSubstrByWidth(label.getString(), w - 26), x, y, SoulMateTheme.TEXT_PRIMARY, false);
		String valStr = (value >= 0 ? "+" : "") + Math.round(value * 100);
		g.text(font, valStr, x + w - font.width(valStr), y, SoulMateTheme.TEXT_SECONDARY, false);
		int barY = y + 10;
		g.fill(x, barY, x + w, barY + 5, 0xFF141922);
		int mid = x + w / 2;
		int fillX = mid + Math.round(value * (w / 2.0f));
		g.fill(Math.min(mid, fillX), barY + 1, Math.max(mid, fillX), barY + 4, accent);
		g.fill(mid, barY, mid + 1, barY + 5, 0xFFCBD5E1);
	}

	private static PsycheView parse(String raw) {
		if (raw == null || raw.isBlank()) {
			return PsycheView.DEFAULT;
		}
		try {
			JsonElement el = JsonParser.parseString(raw);
			if (el == null || !el.isJsonObject()) {
				return PsycheView.DEFAULT;
			}
			JsonObject root = el.getAsJsonObject();
			EmotionType dom = root.has("dom") ? EmotionType.fromKey(root.get("dom").getAsString()) : EmotionType.JOY;
			String tone = root.has("tone") ? root.get("tone").getAsString() : "gentle";
			int burn = root.has("burn") ? root.get("burn").getAsInt() : 0;
			OrderRefusalReason ref = OrderRefusalReason.NONE;
			if (root.has("ref")) {
				try {
					ref = OrderRefusalReason.valueOf(root.get("ref").getAsString());
				} catch (Exception ignored) {
				}
			}
			CharacterAxes axes = CharacterAxes.BALANCED;
			if (root.has("ax") && root.get("ax").isJsonObject()) {
				JsonObject ax = root.getAsJsonObject("ax");
				axes = new CharacterAxes(
						ax.has("k") ? ax.get("k").getAsFloat() : 0.25f,
						ax.has("c") ? ax.get("c").getAsFloat() : 0.15f,
						ax.has("s") ? ax.get("s").getAsFloat() : 0.20f,
						ax.has("d") ? ax.get("d").getAsFloat() : 0.25f);
			}
			Map<EmotionType, Integer> emMap = new EnumMap<>(EmotionType.class);
			if (root.has("em") && root.get("em").isJsonObject()) {
				JsonObject em = root.getAsJsonObject("em");
				for (EmotionType t : EmotionType.values()) {
					emMap.put(t, em.has(t.key()) ? em.get(t.key()).getAsInt() : 0);
				}
			}
			return new PsycheView(dom, tone, burn, ref, axes, Map.copyOf(emMap));
		} catch (Exception ignored) {
			return PsycheView.DEFAULT;
		}
	}
}
