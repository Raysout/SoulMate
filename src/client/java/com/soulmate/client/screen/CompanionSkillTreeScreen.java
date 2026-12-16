package com.soulmate.client.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.core.progression.ProgressionAndHomeService;
import com.soulmate.network.CompanionUiSnapshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 18 Full-Screen 8-Branch Life Skill Tree (keybind [J] or header [✦] shortcut in [K]).
 * Supports draggable panning, observational XP progress bars, and "How it learns" hover tooltips.
 */
public final class CompanionSkillTreeScreen extends Screen {
	private final Screen parent;
	private final CompanionUiSnapshot snapshot;
	private float panX = 0f;
	private float panY = 0f;
	private boolean dragging = false;

	private record BranchCard(Identifier id, int lv, int xp, int next, boolean unlocked) {
	}

	private final List<BranchCard> branches = new ArrayList<>();

	public CompanionSkillTreeScreen(CompanionUiSnapshot snapshot, Screen parent) {
		super(Component.translatable("screen.soulmate.skill_tree.title", snapshot.profile().name()));
		this.snapshot = snapshot;
		this.parent = parent;
		parseBranches(snapshot);
	}

	private void parseBranches(CompanionUiSnapshot s) {
		branches.clear();
		String raw = s.extraSections().get(ProgressionAndHomeService.UI_SECTION_ID);
		if (raw != null && !raw.isBlank()) {
			try {
				JsonElement el = JsonParser.parseString(raw);
				if (el != null && el.isJsonObject() && el.getAsJsonObject().has("branches")) {
					JsonArray arr = el.getAsJsonObject().getAsJsonArray("branches");
					for (JsonElement item : arr) {
						if (!item.isJsonObject()) continue;
						JsonObject o = item.getAsJsonObject();
						Identifier id = Identifier.tryParse(o.get("id").getAsString());
						if (id == null) continue;
						branches.add(new BranchCard(
								id,
								o.has("lv") ? o.get("lv").getAsInt() : 0,
								o.has("xp") ? o.get("xp").getAsInt() : 0,
								o.has("next") ? o.get("next").getAsInt() : 40,
								o.has("ok") && o.get("ok").getAsBoolean()));
					}
				}
			} catch (Exception ignored) {
			}
		}
		if (branches.isEmpty()) {
			String[] defaults = {"lumberjack", "miner", "gardener", "builder", "hunter", "explorer", "protector", "homemaker"};
			for (String d : defaults) {
				branches.add(new BranchCard(Identifier.fromNamespaceAndPath("soulmate", d), 0, 0, 40, false));
			}
		}
	}

	@Override
	protected void init() {
		addRenderableWidget(new SoulMateButton(
				this.width - 144, 8, 72, 18,
				Component.translatable("screen.soulmate.skill_tree.reset_view"),
				SoulMateButton.Style.SECONDARY,
				b -> { panX = 0f; panY = 0f; }));
		addRenderableWidget(new SoulMateButton(
				this.width - 68, 8, 60, 18,
				Component.translatable("screen.soulmate.config.back"),
				SoulMateButton.Style.PRIMARY_GOLD,
				b -> onClose()));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (event.button() == 0) {
			dragging = true;
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging) {
			panX = Math.clamp(panX + (float) dx, -180f, 180f);
			panY = Math.clamp(panY + (float) dy, -120f, 120f);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(0, 0, this.width, this.height, 0xEE0D1218);
		SoulMateTheme.drawFramedPanel(g, 6, 4, this.width - 12, 26, SoulMateTheme.PANEL_BG, SoulMateTheme.GOLD_DARK, true);
		g.text(this.font, Component.translatable("screen.soulmate.skill_tree.title", snapshot.profile().name()),
				14, 13, SoulMateTheme.GOLD_BRIGHT, false);

		int cols = 4;
		int cardW = Math.min(132, Math.max(92, (this.width - 60) / cols));
		int cardH = 68;
		int gapX = 12;
		int gapY = 16;
		int gridW = cols * cardW + (cols - 1) * gapX;
		int gridH = 2 * cardH + gapY;
		int startX = (this.width - gridW) / 2 + Math.round(panX);
		int startY = Math.max(42, (this.height - gridH) / 2 + 8) + Math.round(panY);

		BranchCard hovered = null;
		for (int i = 0; i < Math.min(8, branches.size()); i++) {
			BranchCard bc = branches.get(i);
			int col = i % cols;
			int row = i / cols;
			int cx = startX + col * (cardW + gapX);
			int cy = startY + row * (cardH + gapY);
			boolean isHover = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + cardH;
			if (isHover) {
				hovered = bc;
			}

			int border = isHover ? SoulMateTheme.GOLD_BRIGHT
					: (bc.unlocked() ? SoulMateTheme.ACCENT_GREEN : SoulMateTheme.BORDER_SLATE);
			SoulMateTheme.drawFramedPanel(g, cx, cy, cardW, cardH, SoulMateTheme.CARD_BG, border, bc.unlocked());

			Component name = Component.translatable("branch." + bc.id().getNamespace() + "." + bc.id().getPath() + ".name");
			g.text(this.font, this.font.plainSubstrByWidth(name.getString(), cardW - 12),
					cx + 6, cy + 7, bc.unlocked() ? SoulMateTheme.GOLD_BRIGHT : SoulMateTheme.TEXT_PRIMARY, false);

			Component status = bc.unlocked()
					? Component.translatable("screen.soulmate.progress.level", bc.lv())
					: Component.translatable("screen.soulmate.progress.observing");
			g.text(this.font, status, cx + 6, cy + 20,
					bc.unlocked() ? SoulMateTheme.ACCENT_GREEN : SoulMateTheme.ACCENT_CYAN, false);

			float frac = bc.next() <= 0 ? 1.0f : Math.clamp((float) bc.xp() / bc.next(), 0.0f, 1.0f);
			SoulMateTheme.drawProgressBar(g, cx + 6, cy + 35, cardW - 12, 6, frac,
					bc.unlocked() ? SoulMateTheme.ACCENT_GREEN : SoulMateTheme.ACCENT_CYAN);

			String xpText = bc.next() <= 0 ? "MAX" : (bc.xp() + " / " + bc.next() + " XP");
			g.text(this.font, xpText, cx + 6, cy + 46, SoulMateTheme.TEXT_SECONDARY, false);
		}

		// Bottom hover tooltip ("How it learns")
		if (hovered != null) {
			Component desc = Component.translatable("branch." + hovered.id().getNamespace() + "." + hovered.id().getPath() + ".desc");
			Component tip = Component.translatable("screen.soulmate.skill_tree.how_learns", desc);
			int tw = Math.min(this.width - 24, this.font.width(tip) + 16);
			int tx = (this.width - tw) / 2;
			int ty = this.height - 26;
			SoulMateTheme.drawFramedPanel(g, tx, ty, tw, 18, 0xEE18212C, SoulMateTheme.GOLD, false);
			g.text(this.font, this.font.plainSubstrByWidth(tip.getString(), tw - 12),
					tx + 6, ty + 5, SoulMateTheme.TEXT_PRIMARY, false);
		} else {
			g.centeredText(this.font, Component.translatable("screen.soulmate.skill_tree.hint"),
					this.width / 2, this.height - 18, SoulMateTheme.TEXT_MUTED);
		}

		super.extractRenderState(g, mouseX, mouseY, partialTick);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(parent);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
