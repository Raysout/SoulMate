package com.soulmate.client.ui.widget;

import com.soulmate.client.ui.SoulMateTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * Custom Dark Deepslate + Warm Gold slider replacing vanilla stone-grey {@link AbstractSliderButton}.
 */
public final class SoulMateSlider extends AbstractSliderButton {
	private final double min;
	private final double max;
	private final DoubleFunction<Component> formatter;
	private final DoubleConsumer onChanged;
	private float hoverT = 0.0f;
	private long lastNanos = System.nanoTime();

	public SoulMateSlider(
			int x, int y, int width, int height,
			double min, double max, double initial,
			DoubleFunction<Component> formatter,
			DoubleConsumer onChanged) {
		super(x, y, width, height, Component.empty(), clampRatio(min, max, initial));
		this.min = min;
		this.max = max;
		this.formatter = formatter;
		this.onChanged = onChanged;
		updateMessage();
	}

	private static double clampRatio(double min, double max, double val) {
		if (max <= min) {
			return 0.0;
		}
		return Math.max(0.0, Math.min(1.0, (val - min) / (max - min)));
	}

	public double currentValue() {
		return min + (max - min) * this.value;
	}

	@Override
	protected void updateMessage() {
		setMessage(formatter.apply(currentValue()));
	}

	@Override
	protected void applyValue() {
		onChanged.accept(currentValue());
	}

	@Override
	public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (now - lastNanos) / 1_000_000_000.0f));
		lastNanos = now;

		float target = (this.active && this.isHoveredOrFocused()) ? 1.0f : 0.0f;
		hoverT = SoulMateTheme.lerp(hoverT, target, 1.0f - (float) Math.exp(-18.0 * dt));

		int x = getX();
		int y = getY();
		int w = getWidth();
		int h = getHeight();
		int border = SoulMateTheme.lerpColor(SoulMateTheme.BORDER_SLATE, SoulMateTheme.GOLD, hoverT);

		g.fill(x, y, x + w, y + h, SoulMateTheme.CARD_INNER);
		int fillW = Math.max(0, Math.round((w - 2) * (float) this.value));
		if (fillW > 0) {
			g.fillGradient(x + 1, y + 1, x + 1 + fillW, y + h - 1, SoulMateTheme.GOLD_TINT_BG, 0xCC5A4319);
		}
		g.fill(x, y, x + w, y + 1, border);
		g.fill(x, y + h - 1, x + w, y + h, border);
		g.fill(x, y, x + 1, y + h, border);
		g.fill(x + w - 1, y, x + w, y + h, border);

		int thumbW = 6;
		int thumbX = x + 1 + Math.round((w - 2 - thumbW) * (float) this.value);
		g.fill(thumbX, y + 1, thumbX + thumbW, y + h - 1,
				SoulMateTheme.lerpColor(SoulMateTheme.GOLD, SoulMateTheme.GOLD_BRIGHT, hoverT));

		Font font = Minecraft.getInstance().font;
		g.centeredText(font, getMessage(), x + w / 2, y + (h - 8) / 2, SoulMateTheme.TEXT_PRIMARY);
	}
}
