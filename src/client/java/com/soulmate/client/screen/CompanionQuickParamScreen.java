package com.soulmate.client.screen;

import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.client.ui.SoulMateTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Compact, smoothly animated parameter popover launched from the Radial Wheel when an order/request
 * needs user input (e.g., target block or item name). Preserves input values across resize.
 */
public final class CompanionQuickParamScreen extends Screen {
	private static final long OPEN_ANIM_NANOS = 140_000_000L;

	private final List<TaskParamSpec> params;
	private final Consumer<Map<String, String>> onSubmit;
	private final Map<String, String> drafts = new LinkedHashMap<>();
	private final Map<String, EditBox> inputs = new LinkedHashMap<>();
	private final long openStartNanos = System.nanoTime();

	private int boxX;
	private int boxY;
	private int boxW;
	private int boxH;

	public CompanionQuickParamScreen(
			Component title,
			List<TaskParamSpec> params,
			Consumer<Map<String, String>> onSubmit) {
		super(title);
		this.params = params != null ? params : List.of();
		this.onSubmit = onSubmit;
		for (TaskParamSpec spec : this.params) {
			drafts.put(spec.name(), spec.defaultValue());
		}
	}

	@Override
	protected void init() {
		inputs.clear();
		boxW = 240;
		boxH = 58 + params.size() * 38;
		boxX = (this.width - boxW) / 2;
		boxY = (this.height - boxH) / 2;

		int fieldY = boxY + 30;
		for (TaskParamSpec spec : params) {
			String key = spec.name();
			EditBox box = new EditBox(this.font, boxX + 12, fieldY + 11, boxW - 24, 18, Component.translatable("param.soulmate." + key));
			box.setMaxLength(64);
			box.setValue(drafts.getOrDefault(key, spec.defaultValue()));
			box.setResponder(v -> drafts.put(key, v));
			addRenderableWidget(box);
			inputs.put(key, box);
			fieldY += 38;
		}

		int btnY = boxY + boxH - 26;
		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.menu.start_order"), btn -> submit())
				.bounds(boxX + 12, btnY, (boxW - 30) / 2, 18)
				.build());
		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.menu.close"), btn -> onClose())
				.bounds(boxX + 18 + (boxW - 30) / 2, btnY, (boxW - 30) / 2, 18)
				.build());
	}

	private void submit() {
		Map<String, String> values = new LinkedHashMap<>(drafts);
		onSubmit.accept(values);
		onClose();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		float t = SoulMateTheme.easeOutCubic((System.nanoTime() - openStartNanos) / (float) OPEN_ANIM_NANOS);
		int dy = Math.round((1.0f - t) * 8.0f);

		g.fill(0, 0, this.width, this.height, SoulMateTheme.withAlpha(SoulMateTheme.BG_BACKDROP, t));
		SoulMateTheme.drawFramedPanel(g, boxX, boxY + dy, boxW, boxH, SoulMateTheme.PANEL_BG, SoulMateTheme.GOLD, true);
		g.centeredText(this.font, this.title, boxX + boxW / 2, boxY + 10 + dy, SoulMateTheme.GOLD_BRIGHT);

		int labelY = boxY + 30 + dy;
		for (TaskParamSpec spec : params) {
			Component lbl = Component.translatable("param.soulmate." + spec.name());
			g.text(this.font, lbl, boxX + 12, labelY, SoulMateTheme.TEXT_SECONDARY, false);
			labelY += 38;
		}
		super.extractRenderState(g, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
