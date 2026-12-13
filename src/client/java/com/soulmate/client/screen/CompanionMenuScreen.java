package com.soulmate.client.screen;

import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.network.CancelTaskC2SPayload;
import com.soulmate.network.IssueTaskC2SPayload;
import com.soulmate.network.OpenInventoryC2SPayload;
import com.soulmate.network.SetStanceC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.SubmitRequestC2SPayload;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dynamic Companion Interaction Menu with Registry-First tabs:
 * <ul>
 *   <li><b>Orders</b> — built from {@link com.soulmate.registry.CompanionTaskRegistry}</li>
 *   <li><b>Ask</b> («Попросить») — built from {@link com.soulmate.registry.RequestHandlerRegistry}</li>
 * </ul>
 * Zero hardcoded action buttons: registering a task or request handler automatically exposes it here.
 */
public final class CompanionMenuScreen extends Screen {
	public enum Tab {
		ORDERS,
		ASK
	}

	private final ProfileComponent profile;
	private final String activeSummary;
	private final int inventoryItemCount;
	private CompanionStance currentStance;
	private final int foodLevel;
	private final List<CompanionTaskDefinition> tasks;
	private final List<CompanionRequestHandler> requests;

	private static final int MAX_VISIBLE_ROWS = 5;

	private Tab activeTab = Tab.ORDERS;
	private int selectedTaskIndex = 0;
	private int selectedRequestIndex = 0;
	private int taskScrollOffset = 0;
	private int requestScrollOffset = 0;
	private final Map<String, EditBox> paramInputs = new LinkedHashMap<>();
	private final List<String> paramLabels = new ArrayList<>();
	private final List<Integer> paramLabelY = new ArrayList<>();

	public CompanionMenuScreen(ProfileComponent profile, String activeSummary, int inventoryItemCount) {
		this(profile, activeSummary, inventoryItemCount, CompanionStance.FOLLOW, 20);
	}

	public CompanionMenuScreen(
			ProfileComponent profile,
			String activeSummary,
			int inventoryItemCount,
			CompanionStance currentStance,
			int foodLevel) {
		super(Component.translatable("screen.soulmate.menu.title", profile.name()));
		this.profile = profile;
		this.activeSummary = activeSummary != null ? activeSummary : Component.translatable("screen.soulmate.menu.idle").getString();
		this.inventoryItemCount = inventoryItemCount;
		this.currentStance = currentStance != null ? currentStance : CompanionStance.FOLLOW;
		this.foodLevel = Math.max(0, Math.min(20, foodLevel));
		this.tasks = SoulMateRegistriesImpl.instance().tasks().all();
		this.requests = SoulMateRegistriesImpl.instance().requests().all();
	}

	public void selectTab(Tab tab) {
		if (tab != null && tab != this.activeTab) {
			this.activeTab = tab;
			rebuildWidgets();
		}
	}

	@Override
	protected void init() {
		paramInputs.clear();
		paramLabels.clear();
		paramLabelY.clear();

		int totalW = 340;
		int leftX = (this.width - totalW) / 2;
		int topY = Math.max(58, (this.height - 210) / 2);

		// Top tab switcher + live stance mode toggle (108 + 4 + 108 + 4 + 116 = 340px)
		int tabY = topY - 26;
		Component ordersLabel = Component.translatable("screen.soulmate.menu.tab_orders");
		Component askLabel = Component.translatable("screen.soulmate.menu.tab_ask");
		addRenderableWidget(Button.builder(
						activeTab == Tab.ORDERS ? Component.literal("[" + ordersLabel.getString() + "]") : ordersLabel,
						btn -> selectTab(Tab.ORDERS))
				.bounds(leftX, tabY, 108, 20)
				.build());
		addRenderableWidget(Button.builder(
						activeTab == Tab.ASK ? Component.literal("[" + askLabel.getString() + "]") : askLabel,
						btn -> selectTab(Tab.ASK))
				.bounds(leftX + 112, tabY, 108, 20)
				.build());
		addRenderableWidget(Button.builder(
						Component.translatable("screen.soulmate.menu.stance", Component.translatable(currentStance.translationKey())),
						btn -> cycleStance())
				.bounds(leftX + 224, tabY, 116, 20)
				.build());

		int listW = 136;
		int detailX = leftX + listW + 14;
		int detailW = totalW - listW - 14;

		if (activeTab == Tab.ORDERS) {
			buildOrdersTab(leftX, topY, listW, detailX, detailW);
		} else {
			buildAskTab(leftX, topY, listW, detailX, detailW);
		}

		// Bottom action bar (4 evenly spaced buttons across 340px)
		int bottomY = topY + 150;
		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.menu.inventory"), btn -> openInventory())
				.bounds(leftX, bottomY, 82, 20)
				.build());
		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.menu.cancel"), btn -> cancelOrder())
				.bounds(leftX + 86, bottomY, 82, 20)
				.build());
		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.menu.customize"), btn -> openCustomize())
				.bounds(leftX + 172, bottomY, 82, 20)
				.build());
		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.menu.close"), btn -> onClose())
				.bounds(leftX + 258, bottomY, 82, 20)
				.build());
	}

	private void buildOrdersTab(int leftX, int topY, int listW, int detailX, int detailW) {
		int maxOffset = Math.max(0, tasks.size() - MAX_VISIBLE_ROWS);
		taskScrollOffset = Math.max(0, Math.min(taskScrollOffset, maxOffset));
		int visibleEnd = Math.min(tasks.size(), taskScrollOffset + MAX_VISIBLE_ROWS);
		int rowY = topY;
		for (int i = taskScrollOffset; i < visibleEnd; i++) {
			final int index = i;
			CompanionTaskDefinition def = tasks.get(i);
			String label = (i == selectedTaskIndex ? "> " : "") + localizedTaskName(def);
			addRenderableWidget(Button.builder(Component.literal(label), btn -> selectTask(index))
					.bounds(leftX, rowY, listW, 20)
					.build());
			rowY += 24;
		}
		if (tasks.size() > MAX_VISIBLE_ROWS) {
			addScrollButtons(leftX, topY + MAX_VISIBLE_ROWS * 24, listW, taskScrollOffset > 0, taskScrollOffset < maxOffset);
		}
		if (!tasks.isEmpty()) {
			CompanionTaskDefinition selected = tasks.get(selectedTaskIndex);
			int detailY = buildParamInputs(selected.parameters(), detailX, topY + 28, detailW);
			addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.menu.start_order"), btn -> issueSelectedOrder())
					.bounds(detailX, Math.max(detailY + 4, topY + 114), detailW, 22)
					.build());
		}
	}

	private void buildAskTab(int leftX, int topY, int listW, int detailX, int detailW) {
		int maxOffset = Math.max(0, requests.size() - MAX_VISIBLE_ROWS);
		requestScrollOffset = Math.max(0, Math.min(requestScrollOffset, maxOffset));
		int visibleEnd = Math.min(requests.size(), requestScrollOffset + MAX_VISIBLE_ROWS);
		int rowY = topY;
		for (int i = requestScrollOffset; i < visibleEnd; i++) {
			final int index = i;
			CompanionRequestHandler handler = requests.get(i);
			String label = (i == selectedRequestIndex ? "> " : "") + localizedRequestName(handler);
			addRenderableWidget(Button.builder(Component.literal(label), btn -> selectRequest(index))
					.bounds(leftX, rowY, listW, 20)
					.build());
			rowY += 24;
		}
		if (requests.size() > MAX_VISIBLE_ROWS) {
			addScrollButtons(leftX, topY + MAX_VISIBLE_ROWS * 24, listW, requestScrollOffset > 0, requestScrollOffset < maxOffset);
		}
		if (!requests.isEmpty()) {
			CompanionRequestHandler selected = requests.get(selectedRequestIndex);
			int detailY = buildParamInputs(selected.parameters(), detailX, topY + 28, detailW);
			addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.menu.ask_companion"), btn -> submitSelectedRequest())
					.bounds(detailX, Math.max(detailY + 4, topY + 114), detailW, 22)
					.build());
		}
	}

	private void addScrollButtons(int leftX, int y, int listW, boolean canUp, boolean canDown) {
		int halfW = (listW - 4) / 2;
		Button upBtn = Button.builder(Component.literal("▲"), btn -> scrollActiveList(-1))
				.bounds(leftX, y, halfW, 18)
				.build();
		upBtn.active = canUp;
		Button downBtn = Button.builder(Component.literal("▼"), btn -> scrollActiveList(1))
				.bounds(leftX + halfW + 4, y, listW - halfW - 4, 18)
				.build();
		downBtn.active = canDown;
		addRenderableWidget(upBtn);
		addRenderableWidget(downBtn);
	}

	private void scrollActiveList(int delta) {
		if (activeTab == Tab.ORDERS) {
			int maxOffset = Math.max(0, tasks.size() - MAX_VISIBLE_ROWS);
			int next = Math.max(0, Math.min(maxOffset, taskScrollOffset + delta));
			if (next != taskScrollOffset) {
				taskScrollOffset = next;
				rebuildWidgets();
			}
		} else {
			int maxOffset = Math.max(0, requests.size() - MAX_VISIBLE_ROWS);
			int next = Math.max(0, Math.min(maxOffset, requestScrollOffset + delta));
			if (next != requestScrollOffset) {
				requestScrollOffset = next;
				rebuildWidgets();
			}
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY != 0.0) {
			scrollActiveList(scrollY > 0.0 ? -1 : 1);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	private int buildParamInputs(List<TaskParamSpec> params, int detailX, int startY, int detailW) {
		int y = startY;
		for (int i = 0; i < params.size(); i++) {
			TaskParamSpec spec = params.get(i);
			paramLabels.add(localizedParamLabel(spec));
			paramLabelY.add(y);
			EditBox box = new EditBox(this.font, detailX, y + 12, detailW, 18, Component.literal(spec.name()));
			box.setMaxLength(96);
			box.setValue(spec.defaultValue());
			addRenderableWidget(box);
			paramInputs.put(spec.name(), box);
			y += 36;
		}
		return y;
	}

	private void selectTask(int index) {
		if (index >= 0 && index < tasks.size() && index != selectedTaskIndex) {
			selectedTaskIndex = index;
			rebuildWidgets();
		}
	}

	private void selectRequest(int index) {
		if (index >= 0 && index < requests.size() && index != selectedRequestIndex) {
			selectedRequestIndex = index;
			rebuildWidgets();
		}
	}

	private Map<String, String> collectParams() {
		Map<String, String> params = new LinkedHashMap<>();
		for (Map.Entry<String, EditBox> entry : paramInputs.entrySet()) {
			params.put(entry.getKey(), entry.getValue().getValue());
		}
		return params;
	}

	private void issueSelectedOrder() {
		if (tasks.isEmpty()) {
			return;
		}
		Identifier taskId = tasks.get(selectedTaskIndex).id();
		if (ClientPlayNetworking.canSend(IssueTaskC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, taskId, collectParams()));
		}
		onClose();
	}

	private void submitSelectedRequest() {
		if (requests.isEmpty()) {
			return;
		}
		Identifier reqId = requests.get(selectedRequestIndex).id();
		if (ClientPlayNetworking.canSend(SubmitRequestC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new SubmitRequestC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, reqId, collectParams()));
		}
		onClose();
	}

	private void openInventory() {
		if (ClientPlayNetworking.canSend(OpenInventoryC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new OpenInventoryC2SPayload(SoulMateNetworking.PROTOCOL_VERSION));
		}
	}

	private void cycleStance() {
		currentStance = currentStance.next();
		if (ClientPlayNetworking.canSend(SetStanceC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new SetStanceC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, currentStance.serializedName()));
		}
		rebuildWidgets();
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
		int topY = Math.max(58, (this.height - 210) / 2);
		int detailX = leftX + 150;

		graphics.centeredText(this.font, this.title, this.width / 2, topY - 52, 0xFFFFFFFF);
		Component statusLine = Component.translatable(
				"screen.soulmate.menu.status_line", activeSummary, inventoryItemCount, foodLevel);
		graphics.centeredText(this.font, statusLine, this.width / 2, topY - 40, 0xFFBBBBBB);

		String selTitle = "";
		String selDesc = "";
		if (activeTab == Tab.ORDERS && !tasks.isEmpty()) {
			CompanionTaskDefinition sel = tasks.get(selectedTaskIndex);
			selTitle = localizedTaskName(sel);
			selDesc = localizedTaskDesc(sel);
		} else if (activeTab == Tab.ASK && !requests.isEmpty()) {
			CompanionRequestHandler sel = requests.get(selectedRequestIndex);
			selTitle = localizedRequestName(sel);
			selDesc = localizedRequestDesc(sel);
		}

		if (!selTitle.isEmpty()) {
			graphics.text(this.font, selTitle, detailX, topY, 0xFFFFE080);
			String shortDesc = this.font.width(selDesc) > 186
					? this.font.plainSubstrByWidth(selDesc, 178) + "..."
					: selDesc;
			graphics.text(this.font, shortDesc, detailX, topY + 12, 0xFFCCCCCC);
		}

		for (int i = 0; i < paramLabels.size(); i++) {
			graphics.text(this.font, paramLabels.get(i), detailX, paramLabelY.get(i), 0xFFE0E0E0);
		}
	}

	private static String localizedOrFallback(String key, String fallback) {
		return Component.translatableWithFallback(key, fallback).getString();
	}

	private static String localizedTaskName(CompanionTaskDefinition def) {
		Identifier id = def.id();
		return localizedOrFallback("task." + id.getNamespace() + "." + id.getPath() + ".name", def.displayName());
	}

	private static String localizedTaskDesc(CompanionTaskDefinition def) {
		Identifier id = def.id();
		return localizedOrFallback("task." + id.getNamespace() + "." + id.getPath() + ".desc", def.description());
	}

	private static String localizedRequestName(CompanionRequestHandler handler) {
		Identifier id = handler.id();
		return localizedOrFallback("request." + id.getNamespace() + "." + id.getPath() + ".name", handler.displayName());
	}

	private static String localizedRequestDesc(CompanionRequestHandler handler) {
		Identifier id = handler.id();
		return localizedOrFallback("request." + id.getNamespace() + "." + id.getPath() + ".desc", handler.description());
	}

	private static String localizedParamLabel(TaskParamSpec spec) {
		String key = "param.soulmate." + spec.name();
		return localizedOrFallback(key, spec.name() + " (" + spec.type().name().toLowerCase(java.util.Locale.ROOT) + ")");
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
