package com.soulmate.client.ui.tabs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.core.skill.SkillEventBus;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.UnlockSkillC2SPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stage 7 data-driven Skill Tree tab plugged into {@code CompanionUiTabRegistry} (Stage 6 seam)
 * with zero edits to {@code CompanionMenuScreen}.
 * Uses self-rendering {@link SkillNodeButton} widgets so card icons and text always render cleanly
 * on top of the button background.
 */
public final class SkillsUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("skills");

	private record NodeView(
			Identifier id,
			Identifier branch,
			int tier,
			int cost,
			String iconItem,
			List<Identifier> prereqs,
			String effectBadge) {
		ItemStack resolveIcon() {
			Identifier itemId = Identifier.tryParse(iconItem);
			if (itemId != null) {
				Item item = BuiltInRegistries.ITEM.getValue(itemId);
				if (item != null && item != Items.AIR) {
					return new ItemStack(item);
				}
			}
			return new ItemStack(Items.BOOK);
		}
	}

	private record TreeData(
			int level,
			int xp,
			int nextXp,
			int points,
			Set<Identifier> unlocked,
			Map<Identifier, List<NodeView>> byBranch) {
		static final TreeData EMPTY = new TreeData(1, 0, 100, 0, Set.of(), Map.of());

		boolean isUnlocked(Identifier id) {
			return unlocked.contains(id);
		}

		boolean canUnlock(NodeView n) {
			if (unlocked.contains(n.id) || points < n.cost) {
				return false;
			}
			for (Identifier pre : n.prereqs) {
				if (!unlocked.contains(pre)) {
					return false;
				}
			}
			return true;
		}
	}

	private record NodeRect(NodeView node, int x, int y, int w, int h) {
		boolean contains(int mx, int my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private static final class SkillNodeButton extends Button {
		private final NodeView node;
		private final ItemStack icon;
		private final boolean unlocked;
		private final boolean unlockable;
		private float hoverT = 0.0f;
		private long lastNanos = System.nanoTime();

		SkillNodeButton(int x, int y, int w, int h, NodeView node, boolean unlocked, boolean unlockable, OnPress onPress) {
			super(x, y, w, h, Component.empty(), onPress, Button.DEFAULT_NARRATION);
			this.node = node;
			this.icon = node.resolveIcon();
			this.unlocked = unlocked;
			this.unlockable = unlockable;
			this.active = unlockable;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
			long now = System.nanoTime();
			float dt = Math.min(0.05f, Math.max(0.001f, (now - lastNanos) / 1_000_000_000.0f));
			lastNanos = now;
			float target = (this.active && this.isHoveredOrFocused()) ? 1.0f : 0.0f;
			hoverT = SoulMateTheme.lerp(hoverT, target, 1.0f - (float) Math.exp(-18.0 * dt));

			int x = getX();
			int y = getY();
			int w = getWidth();
			int h = getHeight();

			int bg;
			int border;
			int accentStrip;
			if (unlocked) {
				bg = 0xE622291F;
				border = SoulMateTheme.GOLD;
				accentStrip = SoulMateTheme.GOLD_BRIGHT;
			} else if (unlockable) {
				bg = SoulMateTheme.lerpColor(SoulMateTheme.GOLD_TINT_BG, 0xF53B3221, hoverT);
				border = SoulMateTheme.lerpColor(SoulMateTheme.GOLD, SoulMateTheme.GOLD_BRIGHT, hoverT);
				accentStrip = SoulMateTheme.ACCENT_GREEN;
			} else {
				bg = 0xCC161C24;
				border = 0xFF2D3746;
				accentStrip = SoulMateTheme.BORDER_SLATE;
			}

			// Background + crisp 1px border + left accent bar
			g.fill(x, y, x + w, y + h, bg);
			g.fill(x, y, x + w, y + 1, border);
			g.fill(x, y + h - 1, x + w, y + h, border);
			g.fill(x, y, x + 1, y + h, border);
			g.fill(x + w - 1, y, x + w, y + h, border);
			g.fill(x + 1, y + 1, x + 3, y + h - 1, accentStrip);

			// Item icon on top of background
			int iconY = y + (h - 16) / 2;
			g.fakeItem(icon, x + 5, iconY);

			// High-contrast localized skill name & effect badge
			Font font = Minecraft.getInstance().font;
			int textX = x + 23;
			int textMaxW = Math.max(24, w - 35);
			Component nameComp = localized("skill." + node.id.getNamespace() + "." + node.id.getPath() + ".name", node.id.getPath());
			int nameColor = unlocked ? SoulMateTheme.GOLD_BRIGHT : (unlockable ? SoulMateTheme.TEXT_PRIMARY : SoulMateTheme.TEXT_SECONDARY);
			g.text(font, font.plainSubstrByWidth(nameComp.getString(), textMaxW), textX, y + 4, nameColor, false);

			if (!node.effectBadge.isBlank()) {
				int subColor = unlocked ? SoulMateTheme.ACCENT_GREEN : (unlockable ? SoulMateTheme.GOLD : SoulMateTheme.TEXT_MUTED);
				g.text(font, font.plainSubstrByWidth(node.effectBadge, textMaxW), textX, y + 15, subColor, false);
			}

			// Right status indicator
			String badge = unlocked ? "✓" : (unlockable ? "+" : "·");
			int badgeColor = unlocked ? SoulMateTheme.GOLD_BRIGHT : (unlockable ? SoulMateTheme.ACCENT_GREEN : SoulMateTheme.TEXT_MUTED);
			g.text(font, badge, x + w - 10, y + (h - 8) / 2, badgeColor, false);
		}
	}

	private TreeData cachedData = TreeData.EMPTY;
	private String cachedRawJson = "";
	private final List<NodeRect> layoutRects = new ArrayList<>();

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 30;
	}

	@Override
	public Component title() {
		return Component.translatable("screen.soulmate.tab.skills");
	}

	private TreeData resolveData(CompanionUiContext ctx) {
		String raw = ctx.snapshot().extraSections().getOrDefault(SkillEventBus.UI_SECTION_ID, "");
		if (!raw.equals(cachedRawJson)) {
			cachedRawJson = raw;
			cachedData = parseJson(raw);
		}
		return cachedData;
	}

	@Override
	public void buildWidgets(CompanionUiContext ctx, int x, int y, int w, int h) {
		TreeData data = resolveData(ctx);
		layoutRects.clear();
		if (data.byBranch.isEmpty()) {
			return;
		}
		int headerH = 26;
		int footerH = 18;
		int bodyY = y + headerH + 4;
		int bodyH = Math.max(40, h - headerH - footerH - 8);

		List<Map.Entry<Identifier, List<NodeView>>> branches = new ArrayList<>(data.byBranch.entrySet());
		int colCount = Math.min(3, branches.size());
		int gap = 6;
		int colW = (w - gap * (colCount - 1)) / colCount;
		int nodeH = Math.min(32, Math.max(24, (bodyH - 22) / 3 - 5));

		for (int c = 0; c < colCount; c++) {
			int colX = x + c * (colW + gap);
			List<NodeView> nodes = branches.get(c).getValue();
			int nodeY = bodyY + 16;
			for (int i = 0; i < Math.min(3, nodes.size()); i++) {
				NodeView n = nodes.get(i);
				int nx = colX + 4;
				int nw = colW - 8;
				layoutRects.add(new NodeRect(n, nx, nodeY, nw, nodeH));

				boolean unlocked = data.isUnlocked(n.id);
				boolean unlockable = data.canUnlock(n);
				ctx.addWidget(new SkillNodeButton(
						nx, nodeY, nw, nodeH, n, unlocked, unlockable,
						b -> {
							if (ClientPlayNetworking.canSend(UnlockSkillC2SPayload.TYPE)) {
								ClientPlayNetworking.send(new UnlockSkillC2SPayload(
										SoulMateNetworking.PROTOCOL_VERSION, n.id));
							}
						}));
				nodeY += nodeH + 7;
			}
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
		TreeData data = resolveData(ctx);

		// 1. Header bar: Level + XP Progress + Available Skill Points
		int headerH = 26;
		SoulMateTheme.drawFramedPanel(g, x, y, w, headerH, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);

		Component lvlComp = Component.translatable("screen.soulmate.skills.level", Integer.toString(data.level));
		int lvlW = SoulMateTheme.drawChip(g, font, lvlComp, x + 6, y + 7, 68, SoulMateTheme.GOLD);

		Component ptsComp = Component.translatable("screen.soulmate.skills.points", Integer.toString(data.points));
		int ptsMaxW = 86;
		int ptsActualW = Math.min(ptsMaxW, font.width(ptsComp) + 8);
		int ptsAccent = data.points > 0 ? SoulMateTheme.ACCENT_GREEN : SoulMateTheme.BORDER_SLATE;
		int ptsW = SoulMateTheme.drawChip(g, font, ptsComp, x + w - ptsActualW - 6, y + 7, ptsMaxW, ptsAccent);

		int barX = x + lvlW + 12;
		int barW = Math.max(40, (x + w - ptsW - 12) - barX);
		float xpFrac = data.nextXp > 0 ? (float) data.xp / (float) data.nextXp : 1.0f;
		String xpText = "XP: " + data.xp + " / " + data.nextXp;
		g.text(font, xpText, barX, y + 4, SoulMateTheme.TEXT_SECONDARY, false);
		SoulMateTheme.drawProgressBar(g, barX, y + 15, barW, 6, xpFrac, SoulMateTheme.GOLD_BRIGHT);

		int footerH = 18;
		int bodyY = y + headerH + 4;
		int bodyH = Math.max(40, h - headerH - footerH - 8);

		if (data.byBranch.isEmpty()) {
			SoulMateTheme.drawFramedPanel(g, x, bodyY, w, bodyH, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
			g.centeredText(font, Component.translatable("screen.soulmate.skills.empty"),
					x + w / 2, bodyY + bodyH / 2 - 4, SoulMateTheme.TEXT_SECONDARY);
			return;
		}

		// 2. Branch columns & connector lines (drawn behind SkillNodeButtons)
		List<Map.Entry<Identifier, List<NodeView>>> branches = new ArrayList<>(data.byBranch.entrySet());
		int colCount = Math.min(3, branches.size());
		int gap = 6;
		int colW = (w - gap * (colCount - 1)) / colCount;

		for (int c = 0; c < colCount; c++) {
			int colX = x + c * (colW + gap);
			SoulMateTheme.drawFramedPanel(g, colX, bodyY, colW, bodyH, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);
			Identifier branchId = branches.get(c).getKey();
			Component branchTitle = localized("skill_branch." + branchId.getNamespace() + "." + branchId.getPath(), branchId.getPath());
			g.centeredText(font, font.plainSubstrByWidth(branchTitle.getString(), colW - 8),
					colX + colW / 2, bodyY + 4, SoulMateTheme.GOLD_BRIGHT);
		}

		NodeView hoveredNode = null;
		for (int i = 0; i < layoutRects.size(); i++) {
			NodeRect cur = layoutRects.get(i);
			if (cur.contains(mouseX, mouseY)) {
				hoveredNode = cur.node;
			}
			if (i < layoutRects.size() - 1) {
				NodeRect next = layoutRects.get(i + 1);
				if (cur.node.branch.equals(next.node.branch)) {
					int cx = cur.x + cur.w / 2;
					int lineColor = data.isUnlocked(cur.node.id) ? SoulMateTheme.GOLD : SoulMateTheme.BORDER_SLATE;
					g.fill(cx - 1, cur.y + cur.h, cx + 1, next.y, lineColor);
				}
			}
		}

		// 3. Footer description bar for hovered skill (or general hint)
		int footerY = y + h - footerH;
		SoulMateTheme.drawFramedPanel(g, x, footerY, w, footerH, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);
		Component footerMsg;
		if (hoveredNode != null) {
			footerMsg = localized(
					"skill." + hoveredNode.id.getNamespace() + "." + hoveredNode.id.getPath() + ".desc",
					hoveredNode.effectBadge);
		} else {
			footerMsg = Component.translatable("screen.soulmate.skills.hint");
		}
		g.text(font, font.plainSubstrByWidth(footerMsg.getString(), w - 12),
				x + 6, footerY + 5, SoulMateTheme.TEXT_SECONDARY, false);
	}

	private static Component localized(String key, String fallback) {
		return Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(fallback);
	}

	private static TreeData parseJson(String raw) {
		if (raw == null || raw.isBlank()) {
			return TreeData.EMPTY;
		}
		try {
			JsonElement parsed = JsonParser.parseString(raw);
			if (parsed == null || !parsed.isJsonObject()) {
				return TreeData.EMPTY;
			}
			JsonObject root = parsed.getAsJsonObject();
			int lvl = root.has("lvl") ? root.get("lvl").getAsInt() : 1;
			int xp = root.has("xp") ? root.get("xp").getAsInt() : 0;
			int next = root.has("next") ? root.get("next").getAsInt() : 100;
			int pts = root.has("pts") ? root.get("pts").getAsInt() : 0;

			Set<Identifier> unlocked = new LinkedHashSet<>();
			if (root.has("u") && root.get("u").isJsonArray()) {
				for (JsonElement el : root.getAsJsonArray("u")) {
					Identifier id = Identifier.tryParse(el.getAsString());
					if (id != null) {
						unlocked.add(id);
					}
				}
			}

			Map<Identifier, List<NodeView>> byBranch = new LinkedHashMap<>();
			if (root.has("n") && root.get("n").isJsonArray()) {
				JsonArray arr = root.getAsJsonArray("n");
				for (JsonElement el : arr) {
					if (!el.isJsonObject()) {
						continue;
					}
					JsonObject no = el.getAsJsonObject();
					Identifier id = no.has("id") ? Identifier.tryParse(no.get("id").getAsString()) : null;
					Identifier branch = no.has("b") ? Identifier.tryParse(no.get("b").getAsString()) : null;
					if (id == null || branch == null) {
						continue;
					}
					int tier = no.has("t") ? no.get("t").getAsInt() : 1;
					int cost = no.has("c") ? no.get("c").getAsInt() : 1;
					String icon = no.has("i") ? no.get("i").getAsString() : "minecraft:book";
					List<Identifier> prereqs = new ArrayList<>();
					if (no.has("p") && no.get("p").isJsonArray()) {
						for (JsonElement pe : no.getAsJsonArray("p")) {
							Identifier pid = Identifier.tryParse(pe.getAsString());
							if (pid != null) {
								prereqs.add(pid);
							}
						}
					}
					StringBuilder effText = new StringBuilder();
					if (no.has("e") && no.get("e").isJsonArray()) {
						for (JsonElement ee : no.getAsJsonArray("e")) {
							if (!ee.isJsonObject()) {
								continue;
							}
							JsonObject eo = ee.getAsJsonObject();
							String k = eo.has("k") ? eo.get("k").getAsString() : "";
							double v = eo.has("v") ? eo.get("v").getAsDouble() : 0.0;
							if (effText.length() > 0) {
								effText.append(" • ");
							}
							effText.append(formatEffectShort(k, v));
						}
					}
					byBranch.computeIfAbsent(branch, k -> new ArrayList<>())
							.add(new NodeView(id, branch, tier, cost, icon, prereqs, effText.toString()));
				}
			}
			for (List<NodeView> list : byBranch.values()) {
				list.sort(Comparator.comparingInt(NodeView::tier));
			}
			return new TreeData(lvl, xp, next, pts, unlocked, byBranch);
		} catch (Exception ignored) {
			return TreeData.EMPTY;
		}
	}

	private static String formatEffectShort(String key, double val) {
		return switch (key) {
			case "break_speed" -> "+" + Math.round(val * 100) + "% " + localized("skill_effect.soulmate.break_speed", "mine").getString();
			case "move_speed" -> "+" + Math.round(val * 100) + "% " + localized("skill_effect.soulmate.move_speed", "speed").getString();
			case "scan_radius" -> "+" + Math.round(val) + " " + localized("skill_effect.soulmate.scan_radius", "range").getString();
			case "safe_drop_height" -> "+" + Math.round(val) + " " + localized("skill_effect.soulmate.safe_drop_height", "drop").getString();
			case "bonus_drop_chance" -> "+" + Math.round(val * 100) + "% " + localized("skill_effect.soulmate.bonus_drop_chance", "loot").getString();
			case "combat_damage" -> "+" + Math.round(val * 100) + "% " + localized("skill_effect.soulmate.combat_damage", "dmg").getString();
			default -> key + " +" + val;
		};
	}
}
