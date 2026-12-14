package com.soulmate.client.ui.tabs;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.client.ui.widget.SoulMateEditBox;
import com.soulmate.core.dialogue.DialogueHistoryMemory;
import com.soulmate.core.dialogue.DialogueService;
import com.soulmate.network.SendChatMessageC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 8 Companion Chat tab plugged into {@code CompanionUiTabRegistry} (Stage 6 seam)
 * with zero edits to {@code CompanionMenuScreen}.
 */
public final class ChatUiTab implements CompanionUiTab {
	public static final Identifier ID = SoulMateMod.id("chat");
	private static final String DRAFT_KEY = "chat_input";

	private record ChatLine(boolean player, String text) {
	}

	private record ChatState(String mode, String provider, List<ChatLine> lines) {
		static final ChatState EMPTY = new ChatState("auto", "offline", List.of());
	}

	private String cachedRaw = "";
	private ChatState cachedState = ChatState.EMPTY;
	private SoulMateEditBox inputBox;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int order() {
		return 35;
	}

	@Override
	public Component title() {
		return Component.translatable("screen.soulmate.tab.chat");
	}

	private ChatState resolveState(CompanionUiContext ctx) {
		String raw = ctx.snapshot().extraSections().getOrDefault(DialogueHistoryMemory.UI_SECTION_ID, "");
		if (!raw.equals(cachedRaw)) {
			cachedRaw = raw;
			cachedState = parseJson(raw);
		}
		return cachedState;
	}

	@Override
	public void buildWidgets(CompanionUiContext ctx, int x, int y, int w, int h) {
		Font font = Minecraft.getInstance().font;

		// Quick-prompt chips row just above input bar
		int inputH = 18;
		int inputY = y + h - inputH - 2;
		int chipsY = inputY - 19;

		String[][] quickPrompts = {
				{"screen.soulmate.chat.quick.status", "screen.soulmate.chat.quick.status.prompt"},
				{"screen.soulmate.chat.quick.wood", "screen.soulmate.chat.quick.wood.prompt"},
				{"screen.soulmate.chat.quick.food", "screen.soulmate.chat.quick.food.prompt"},
				{"screen.soulmate.chat.quick.follow", "screen.soulmate.chat.quick.follow.prompt"}
		};
		int chipX = x + 2;
		for (String[] qp : quickPrompts) {
			Component label = Component.translatable(qp[0]);
			int chipW = Math.min(96, Math.max(46, font.width(label) + 12));
			if (chipX + chipW > x + w - 2) {
				break;
			}
			String promptKey = qp[1];
			ctx.addWidget(new SoulMateButton(
					chipX, chipsY, chipW, 15, label, SoulMateButton.Style.SECONDARY,
					btn -> sendChat(ctx, Component.translatable(promptKey).getString())));
			chipX += chipW + 4;
		}

		// Input box + Send button
		Component sendLabel = Component.translatable("screen.soulmate.chat.send");
		int sendW = Math.max(54, font.width(sendLabel) + 14);
		int boxW = Math.max(80, w - sendW - 6);

		this.inputBox = new SoulMateEditBox(
				font, x + 2, inputY, boxW, inputH,
				Component.translatable("screen.soulmate.chat.placeholder"));
		this.inputBox.setMaxLength(DialogueService.MAX_PLAYER_MESSAGE_LENGTH);
		this.inputBox.setValue(ctx.draftValues().getOrDefault(DRAFT_KEY, ""));
		this.inputBox.setResponder(val -> ctx.draftValues().put(DRAFT_KEY, val));
		ctx.addWidget(this.inputBox);

		ctx.addWidget(new SoulMateButton(
				x + boxW + 6, inputY, sendW - 2, inputH,
				sendLabel, SoulMateButton.Style.PRIMARY_GOLD,
				btn -> sendCurrentDraft(ctx)));
	}

	private void sendCurrentDraft(CompanionUiContext ctx) {
		String text = inputBox != null ? inputBox.getValue() : ctx.draftValues().getOrDefault(DRAFT_KEY, "");
		if (text == null || text.isBlank()) {
			return;
		}
		sendChat(ctx, text.trim());
		ctx.draftValues().put(DRAFT_KEY, "");
		if (inputBox != null) {
			inputBox.setValue("");
		}
	}

	private void sendChat(CompanionUiContext ctx, String text) {
		if (text == null || text.isBlank()) {
			return;
		}
		if (ClientPlayNetworking.canSend(SendChatMessageC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new SendChatMessageC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, text));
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
		ChatState state = resolveState(ctx);

		// Header status bar: AI mode + active provider + @Name / /sm hint
		int headerH = 20;
		SoulMateTheme.drawFramedPanel(g, x, y, w, headerH, SoulMateTheme.CARD_BG, SoulMateTheme.BORDER_SLATE, false);

		Component modeChip = Component.translatable("screen.soulmate.chat.mode", state.mode());
		int modeW = SoulMateTheme.drawChip(g, font, modeChip, x + 5, y + 4, 96, SoulMateTheme.ACCENT_CYAN);

		String shortProv = state.provider().contains(":")
				? state.provider().substring(state.provider().indexOf(':') + 1)
				: state.provider();
		int provW = SoulMateTheme.drawChip(g, font, Component.literal(shortProv), x + modeW + 10, y + 4, 110, SoulMateTheme.GOLD);

		Component hint = Component.translatable("screen.soulmate.chat.hint", ctx.snapshot().profile().name());
		int hintX = x + modeW + provW + 18;
		int hintMaxW = (x + w - 6) - hintX;
		if (hintMaxW > 40) {
			g.text(font, font.plainSubstrByWidth(hint.getString(), hintMaxW), hintX, y + 6, SoulMateTheme.TEXT_MUTED, false);
		}

		// Chat log viewport
		int logY = y + headerH + 4;
		int logH = Math.max(40, h - headerH - 44);
		SoulMateTheme.drawFramedPanel(g, x, logY, w, logH, SoulMateTheme.CARD_INNER, SoulMateTheme.BORDER_SLATE, false);

		if (state.lines().isEmpty()) {
			g.centeredText(
					font,
					Component.translatable("screen.soulmate.chat.empty", ctx.snapshot().profile().name()),
					x + w / 2,
					logY + logH / 2 - 4,
					SoulMateTheme.TEXT_SECONDARY);
			return;
		}

		// Wrap messages into visual rows and render bottom-aligned (newest visible)
		int textMaxW = Math.max(60, w - 16);
		record WrappedRow(FormattedCharSequence seq, int color) {
		}
		List<WrappedRow> rows = new ArrayList<>();
		String compName = ctx.snapshot().profile().name();
		for (ChatLine line : state.lines()) {
			String prefix = line.player ? "> " : (compName + ": ");
			int color = line.player ? SoulMateTheme.ACCENT_CYAN : SoulMateTheme.TEXT_PRIMARY;
			List<FormattedCharSequence> wrapped = font.split(Component.literal(prefix + line.text), textMaxW);
			for (FormattedCharSequence seq : wrapped) {
				rows.add(new WrappedRow(seq, color));
			}
		}

		int lineH = 10;
		int maxVisible = Math.max(1, (logH - 8) / lineH);
		int startIdx = Math.max(0, rows.size() - maxVisible);
		int drawY = logY + 5;
		for (int i = startIdx; i < rows.size(); i++) {
			WrappedRow row = rows.get(i);
			g.text(font, row.seq, x + 7, drawY, row.color, false);
			drawY += lineH;
		}
	}

	private static ChatState parseJson(String raw) {
		if (raw == null || raw.isBlank()) {
			return ChatState.EMPTY;
		}
		try {
			JsonElement el = JsonParser.parseString(raw);
			if (el == null || !el.isJsonObject()) {
				return ChatState.EMPTY;
			}
			JsonObject root = el.getAsJsonObject();
			String mode = root.has("mode") ? root.get("mode").getAsString() : "auto";
			String provider = root.has("provider") ? root.get("provider").getAsString() : "offline";
			List<ChatLine> lines = new ArrayList<>();
			if (root.has("h") && root.get("h").isJsonArray()) {
				for (JsonElement item : root.getAsJsonArray("h")) {
					if (!item.isJsonObject()) {
						continue;
					}
					JsonObject o = item.getAsJsonObject();
					boolean isPlayer = o.has("s") && "p".equals(o.get("s").getAsString());
					String text = o.has("t") ? o.get("t").getAsString() : "";
					if (!text.isBlank()) {
						lines.add(new ChatLine(isPlayer, text));
					}
				}
			}
			return new ChatState(mode, provider, List.copyOf(lines));
		} catch (Exception ignored) {
			return ChatState.EMPTY;
		}
	}
}
