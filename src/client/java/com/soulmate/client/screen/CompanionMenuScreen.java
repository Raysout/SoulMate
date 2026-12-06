package com.soulmate.client.screen;

import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.network.CancelTaskC2SPayload;
import com.soulmate.network.IssueTaskC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dynamic Companion Orders Menu (Registry-First: zero hardcoded task buttons!).
 * Automatically builds task list buttons and parameter inputs from {@link com.soulmate.registry.CompanionTaskRegistry}.
 */
public final class CompanionMenuScreen extends Screen {
	private final ProfileComponent profile;
	private final String activeTaskSummary;
	private final int inventoryItemCount;
	private final List<CompanionTaskDefinition> tasks;

	private int selectedTaskIndex = 0;
	private final Map<String, EditBox> paramInputs = new LinkedHashMap<>();
	private final List<String> paramLabels = new ArrayList<>();
	private final List<Integer> paramLabelY = new ArrayList<>();

	public CompanionMenuScreen(ProfileComponent profile, String activeTaskSummary, int inventoryItemCount) {
		super(Component.literal(profile.name() + " — Orders"));
		this.profile = profile;
		this.activeTaskSummary = activeTaskSummary != null ? activeTaskSummary : "Idle";
		this.inventoryItemCount = inventoryItemCount;
		this.tasks = SoulMateRegistriesImpl.instance().tasks().all();
	}

	@Override
	protected void init() {
		paramInputs.clear();
		paramLabels.clear();
		paramLabelY.clear();

		int totalW = 340;
		int leftX = (this.width - totalW) / 2;
		int topY = Math.max(42, (this.height - 210) / 2);

		// Left column: dynamic buttons for every registered task
		int listW = 136;
		int rowY = topY;
		for (int i = 0; i < tasks.size(); i++) {
			final int index = i;
			CompanionTaskDefinition def = tasks.get(i);
			String label = (i == selectedTaskIndex ? "> " : "") + def.displayName();
			addRenderableWidget(Button.builder(Component.literal(label), btn -> selectTask(index))
					.bounds(leftX, rowY, listW, 20)
					.build());
			rowY += 24;
		}

		// Right column: dynamic parameter EditBoxes for the selected task
		int detailX = leftX + listW + 14;
		int detailW = totalW - listW - 14;
		int detailY = topY + 28;

		if (!tasks.isEmpty()) {
			CompanionTaskDefinition selected = tasks.get(selectedTaskIndex);
			List<TaskParamSpec> params = selected.parameters();
			for (int i = 0; i < params.size(); i++) {
				TaskParamSpec spec = params.get(i);
				paramLabels.add(spec.name() + " (" + spec.type().name().toLowerCase() + ")");
				paramLabelY.add(detailY);
				EditBox box = new EditBox(this.font, detailX, detailY + 12, detailW, 18, Component.literal(spec.name()));
				box.setMaxLength(96);
				box.setValue(spec.defaultValue());
				addRenderableWidget(box);
				paramInputs.put(spec.name(), box);
				detailY += 36;
			}

			addRenderableWidget(Button.builder(Component.literal("Start Order"), btn -> issueSelectedOrder())
					.bounds(detailX, Math.max(detailY + 4, topY + 114), detailW, 22)
					.build());
		}

		// Bottom action bar
		int bottomY = topY + 150;
		addRenderableWidget(Button.builder(Component.literal("Cancel Order"), btn -> cancelOrder())
				.bounds(leftX, bottomY, 110, 20)
				.build());
		addRenderableWidget(Button.builder(Component.literal("Customize..."), btn -> openCustomize())
				.bounds(leftX + 115, bottomY, 110, 20)
				.build());
		addRenderableWidget(Button.builder(Component.literal("Close"), btn -> onClose())
				.bounds(leftX + 230, bottomY, 110, 20)
				.build());
	}

	private void selectTask(int index) {
		if (index >= 0 && index < tasks.size() && index != selectedTaskIndex) {
			selectedTaskIndex = index;
			rebuildWidgets();
		}
	}

	private void issueSelectedOrder() {
		if (tasks.isEmpty()) {
			return;
		}
		CompanionTaskDefinition selected = tasks.get(selectedTaskIndex);
		Map<String, String> params = new LinkedHashMap<>();
		for (Map.Entry<String, EditBox> entry : paramInputs.entrySet()) {
			params.put(entry.getKey(), entry.getValue().getValue());
		}
		if (ClientPlayNetworking.canSend(IssueTaskC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, selected.id(), params));
		}
		onClose();
	}

	private void cancelOrder() {
		if (ClientPlayNetworking.canSend(CancelTaskC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new CancelTaskC2SPayload(SoulMateNetworking.PROTOCOL_VERSION));
		}
		onClose();
	}

	private void openCustomize() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(new OnboardingScreen(profile));
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		int totalW = 340;
		int leftX = (this.width - totalW) / 2;
		int topY = Math.max(42, (this.height - 210) / 2);
		int detailX = leftX + 150;

		graphics.centeredText(this.font, this.title, this.width / 2, topY - 26, 0xFFFFFFFF);
		String statusLine = "Status: " + activeTaskSummary + "  |  Bag: " + inventoryItemCount + " item(s)";
		graphics.centeredText(this.font, statusLine, this.width / 2, topY - 12, 0xFFBBBBBB);

		if (!tasks.isEmpty()) {
			CompanionTaskDefinition selected = tasks.get(selectedTaskIndex);
			graphics.text(this.font, selected.displayName(), detailX, topY, 0xFFFFE080);
			String shortDesc = selected.description().length() > 38
					? selected.description().substring(0, 38) + "..."
					: selected.description();
			graphics.text(this.font, shortDesc, detailX, topY + 12, 0xFFCCCCCC);
		}

		for (int i = 0; i < paramLabels.size(); i++) {
			graphics.text(this.font, paramLabels.get(i), detailX, paramLabelY.get(i), 0xFFE0E0E0);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
