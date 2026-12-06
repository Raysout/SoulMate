package com.soulmate.client.screen;

import com.soulmate.client.compat.gender.WildfireGenderBridge;
import com.soulmate.compat.gender.FemaleGenderCompatConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * Optional appearance & physics customization screen for Female Gender Mod ({@code female_gender_mod})
 * soft compatibility. Accessible from {@link OnboardingScreen} only when the bridge is active.
 */
public final class FemaleGenderCompatScreen extends Screen {
	private final Screen parent;
	private FemaleGenderCompatConfig draft;

	public FemaleGenderCompatScreen(Screen parent) {
		super(Component.translatable("screen.soulmate.gender_compat.title"));
		this.parent = parent;
		this.draft = WildfireGenderBridge.config();
	}

	@Override
	protected void init() {
		int colW = 148;
		int gap = 8;
		int totalW = colW * 2 + gap;
		int leftX = (this.width - totalW) / 2;
		int rightX = leftX + colW + gap;
		int y = Math.max(42, (this.height - 170) / 2);

		addSlider(leftX, y, colW,
				FemaleGenderCompatConfig.MIN_BUST_SIZE, FemaleGenderCompatConfig.MAX_BUST_SIZE, draft.bustSize(),
				v -> Component.translatable("screen.soulmate.gender_compat.bust_size", Math.round(v * 100.0)),
				v -> updateDraft(new FemaleGenderCompatConfig(
						(float) v, draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
						draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor())));

		addSlider(rightX, y, colW,
				FemaleGenderCompatConfig.MIN_CLEAVAGE, FemaleGenderCompatConfig.MAX_CLEAVAGE, draft.cleavage(),
				v -> Component.translatable("screen.soulmate.gender_compat.cleavage", Math.round(v * 100.0)),
				v -> updateDraft(new FemaleGenderCompatConfig(
						draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), (float) v,
						draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor())));
		y += 24;

		addSlider(leftX, y, colW,
				FemaleGenderCompatConfig.MIN_OFFSET_XY, FemaleGenderCompatConfig.MAX_OFFSET_XY, draft.xOffset(),
				v -> Component.translatable("screen.soulmate.gender_compat.offset_x", String.format("%.2f", v)),
				v -> updateDraft(new FemaleGenderCompatConfig(
						draft.bustSize(), (float) v, draft.yOffset(), draft.zOffset(), draft.cleavage(),
						draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor())));

		addSlider(rightX, y, colW,
				FemaleGenderCompatConfig.MIN_OFFSET_XY, FemaleGenderCompatConfig.MAX_OFFSET_XY, draft.yOffset(),
				v -> Component.translatable("screen.soulmate.gender_compat.offset_y", String.format("%.2f", v)),
				v -> updateDraft(new FemaleGenderCompatConfig(
						draft.bustSize(), draft.xOffset(), (float) v, draft.zOffset(), draft.cleavage(),
						draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor())));
		y += 24;

		addSlider(leftX, y, colW,
				FemaleGenderCompatConfig.MIN_OFFSET_Z, FemaleGenderCompatConfig.MAX_OFFSET_Z, draft.zOffset(),
				v -> Component.translatable("screen.soulmate.gender_compat.offset_z", String.format("%.2f", v)),
				v -> updateDraft(new FemaleGenderCompatConfig(
						draft.bustSize(), draft.xOffset(), draft.yOffset(), (float) v, draft.cleavage(),
						draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor())));

		addSlider(rightX, y, colW,
				FemaleGenderCompatConfig.MIN_BOUNCE, FemaleGenderCompatConfig.MAX_BOUNCE, draft.bounceMultiplier(),
				v -> Component.translatable("screen.soulmate.gender_compat.bounce", Math.round((v / FemaleGenderCompatConfig.MAX_BOUNCE) * 100.0)),
				v -> updateDraft(new FemaleGenderCompatConfig(
						draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
						draft.physicsEnabled(), draft.uniboob(), (float) v, draft.floppiness(), draft.showInArmor())));
		y += 24;

		addSlider(leftX, y, colW,
				FemaleGenderCompatConfig.MIN_FLOPPINESS, FemaleGenderCompatConfig.MAX_FLOPPINESS, draft.floppiness(),
				v -> Component.translatable("screen.soulmate.gender_compat.floppiness", Math.round(v * 100.0)),
				v -> updateDraft(new FemaleGenderCompatConfig(
						draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
						draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), (float) v, draft.showInArmor())));

		addRenderableWidget(Button.builder(physicsLabel(), btn -> {
					updateDraft(new FemaleGenderCompatConfig(
							draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
							!draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor()));
					btn.setMessage(physicsLabel());
				})
				.bounds(rightX, y, colW, 20)
				.build());
		y += 24;

		addRenderableWidget(Button.builder(dualPhysicsLabel(), btn -> {
					updateDraft(new FemaleGenderCompatConfig(
							draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
							draft.physicsEnabled(), !draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor()));
					btn.setMessage(dualPhysicsLabel());
				})
				.bounds(leftX, y, colW, 20)
				.build());

		addRenderableWidget(Button.builder(showInArmorLabel(), btn -> {
					updateDraft(new FemaleGenderCompatConfig(
							draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
							draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), !draft.showInArmor()));
					btn.setMessage(showInArmorLabel());
				})
				.bounds(rightX, y, colW, 20)
				.build());
		y += 28;

		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.gender_compat.reset"), btn -> {
					updateDraft(FemaleGenderCompatConfig.DEFAULT);
					rebuildWidgets();
				})
				.bounds(leftX, y, colW, 20)
				.build());

		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.gender_compat.done"), btn -> onClose())
				.bounds(rightX, y, colW, 20)
				.build());
	}

	private void addSlider(
			int x,
			int y,
			int width,
			double min,
			double max,
			double current,
			DoubleFunction<Component> labelFactory,
			DoubleConsumer onChanged) {
		double normalized = max > min ? (current - min) / (max - min) : 0.0;
		normalized = Math.max(0.0, Math.min(1.0, normalized));
		addRenderableWidget(new RangeSlider(x, y, width, 20, min, max, normalized, labelFactory, onChanged));
	}

	private void updateDraft(FemaleGenderCompatConfig next) {
		this.draft = next;
		WildfireGenderBridge.updateConfig(next, false);
	}

	private Component physicsLabel() {
		return Component.translatable(
				"screen.soulmate.gender_compat.physics",
				Component.translatable(draft.physicsEnabled() ? "options.on" : "options.off"));
	}

	private Component dualPhysicsLabel() {
		return Component.translatable(
				"screen.soulmate.gender_compat.dual_physics",
				Component.translatable(!draft.uniboob() ? "options.on" : "options.off"));
	}

	private Component showInArmorLabel() {
		return Component.translatable(
				"screen.soulmate.gender_compat.show_in_armor",
				Component.translatable(draft.showInArmor() ? "options.on" : "options.off"));
	}

	@Override
	public void onClose() {
		WildfireGenderBridge.updateConfig(draft, true);
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		int topY = Math.max(16, (this.height - 170) / 2 - 22);
		graphics.centeredText(this.font, this.title, this.width / 2, topY, 0xFFFFFFFF);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static final class RangeSlider extends AbstractSliderButton {
		private final double min;
		private final double max;
		private final DoubleFunction<Component> labelFactory;
		private final DoubleConsumer onChanged;

		RangeSlider(
				int x,
				int y,
				int width,
				int height,
				double min,
				double max,
				double normalized,
				DoubleFunction<Component> labelFactory,
				DoubleConsumer onChanged) {
			super(x, y, width, height, labelFactory.apply(min + normalized * (max - min)), normalized);
			this.min = min;
			this.max = max;
			this.labelFactory = labelFactory;
			this.onChanged = onChanged;
		}

		@Override
		protected void updateMessage() {
			setMessage(labelFactory.apply(actualValue()));
		}

		@Override
		protected void applyValue() {
			onChanged.accept(actualValue());
		}

		private double actualValue() {
			return min + this.value * (max - min);
		}
	}
}
