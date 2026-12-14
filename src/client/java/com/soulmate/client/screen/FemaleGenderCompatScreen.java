package com.soulmate.client.screen;

import com.soulmate.client.compat.gender.WildfireGenderBridge;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.client.ui.widget.SoulMateSlider;
import com.soulmate.compat.gender.FemaleGenderCompatConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * Dark Deepslate + Warm Gold appearance &amp; physics customization screen for Female Gender Mod soft compatibility.
 */
public final class FemaleGenderCompatScreen extends Screen {
	private static final long OPEN_ANIM_NANOS = 170_000_000L;

	private final Screen parent;
	private FemaleGenderCompatConfig draft;
	private final long openStartNanos = System.nanoTime();
	private int panelX;
	private int panelY;
	private int panelW;
	private int panelH;

	public FemaleGenderCompatScreen(Screen parent) {
		super(Component.translatable("screen.soulmate.gender_compat.title"));
		this.parent = parent;
		this.draft = WildfireGenderBridge.config();
	}

	@Override
	protected void init() {
		panelW = Math.min(332, this.width - 16);
		panelH = 196;
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;

		int gap = 8;
		int colW = (panelW - 24 - gap) / 2;
		int leftX = panelX + 12;
		int rightX = leftX + colW + gap;
		int y = panelY + 28;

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

		addRenderableWidget(new SoulMateButton(rightX, y, colW, 20, physicsLabel(), SoulMateButton.Style.SECONDARY, btn -> {
			updateDraft(new FemaleGenderCompatConfig(
					draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
					!draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor()));
			btn.setMessage(physicsLabel());
		}));
		y += 24;

		addRenderableWidget(new SoulMateButton(leftX, y, colW, 20, dualPhysicsLabel(), SoulMateButton.Style.SECONDARY, btn -> {
			updateDraft(new FemaleGenderCompatConfig(
					draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
					draft.physicsEnabled(), !draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), draft.showInArmor()));
			btn.setMessage(dualPhysicsLabel());
		}));

		addRenderableWidget(new SoulMateButton(rightX, y, colW, 20, showInArmorLabel(), SoulMateButton.Style.SECONDARY, btn -> {
			updateDraft(new FemaleGenderCompatConfig(
					draft.bustSize(), draft.xOffset(), draft.yOffset(), draft.zOffset(), draft.cleavage(),
					draft.physicsEnabled(), draft.uniboob(), draft.bounceMultiplier(), draft.floppiness(), !draft.showInArmor()));
			btn.setMessage(showInArmorLabel());
		}));
		y += 28;

		addRenderableWidget(new SoulMateButton(
				leftX, y, colW, 20, Component.translatable("screen.soulmate.gender_compat.reset"),
				SoulMateButton.Style.SECONDARY, btn -> {
					updateDraft(FemaleGenderCompatConfig.DEFAULT);
					rebuildWidgets();
				}));

		addRenderableWidget(new SoulMateButton(
				rightX, y, colW, 20, Component.translatable("screen.soulmate.gender_compat.done"),
				SoulMateButton.Style.PRIMARY_GOLD, btn -> onClose()));
	}

	private void addSlider(
			int x, int y, int width,
			double min, double max, double current,
			DoubleFunction<Component> labelFactory,
			DoubleConsumer onChanged) {
		addRenderableWidget(new SoulMateSlider(x, y, width, 20, min, max, current, labelFactory, onChanged));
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
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		float t = SoulMateTheme.easeOutCubic((System.nanoTime() - openStartNanos) / (float) OPEN_ANIM_NANOS);
		int dy = Math.round((1.0f - t) * 8.0f);

		g.fill(0, 0, this.width, this.height, SoulMateTheme.withAlpha(SoulMateTheme.BG_BACKDROP, t));
		g.pose().pushMatrix();
		if (dy != 0) {
			g.pose().translate(0.0f, dy);
		}
		SoulMateTheme.drawFramedPanel(g, panelX, panelY, panelW, panelH,
				SoulMateTheme.withAlpha(SoulMateTheme.PANEL_BG, t), SoulMateTheme.GOLD_DARK, true);
		g.centeredText(this.font, this.title, panelX + panelW / 2, panelY + 10, SoulMateTheme.GOLD_BRIGHT);
		super.extractRenderState(g, mouseX, mouseY - dy, partialTick);
		g.pose().popMatrix();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
