package com.soulmate.client.screen;

import com.soulmate.api.mind.CompanionStance;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.CompanionUiTabRegistry;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.tabs.JournalUiTab;
import com.soulmate.client.ui.tabs.OverviewUiTab;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.network.CancelTaskC2SPayload;
import com.soulmate.network.CompanionUiSnapshot;
import com.soulmate.network.IssueTaskC2SPayload;
import com.soulmate.network.OpenInventoryC2SPayload;
import com.soulmate.network.SetStanceC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.SubmitRequestC2SPayload;
import com.soulmate.network.WaypointGotoC2SPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thin, smoothly animated Variant 1 Tab-Host for SoulMate's Main Companion Menu.
 * All tabs are loaded dynamically from {@link CompanionUiTabRegistry}; future stages (Skills)
 * and third-party addons add tabs without modifying this class.
 */
public final class CompanionMenuScreen extends Screen implements CompanionUiContext {
	public enum Tab {
		ORDERS,
		ASK,
		OVERVIEW,
		JOURNAL
	}

	private static final long OPEN_ANIM_NANOS = 180_000_000L;
	private static final long TAB_ANIM_NANOS = 140_000_000L;

	private CompanionUiSnapshot snapshot;
	private Identifier activeTabId = OverviewUiTab.ID;
	private final Map<String, String> draftValues = new LinkedHashMap<>();
	private final long openStartNanos = System.nanoTime();
	private long tabSwitchNanos = System.nanoTime();

	private int panelX;
	private int panelY;
	private int panelW;
	private int panelH;
	private int contentX;
	private int contentY;
	private int contentW;
	private int contentH;

	public CompanionMenuScreen(CompanionUiSnapshot snapshot) {
		super(Component.translatable("screen.soulmate.menu.title", snapshot.profile().name()));
		this.snapshot = snapshot;
	}

	public CompanionMenuScreen(
			ProfileComponent profile,
			String activeSummary,
			int inventoryItemCount,
			CompanionStance currentStance,
			int foodLevel) {
		this(new CompanionUiSnapshot(
				-1, profile, 20.0f, 20.0f, foodLevel, 0.7f, 50.0f, "ACQUAINTANCE",
				(currentStance != null ? currentStance : CompanionStance.FOLLOW).serializedName(),
				activeSummary != null ? activeSummary : "", 0.0f, inventoryItemCount,
				"", "", 0, 0, 0, "balanced", List.of(), List.of(), List.of(), List.of(), Map.of()));
	}

	public void applyLiveSnapshot(CompanionUiSnapshot updated) {
		if (updated != null) {
			boolean waypointsChanged = !updated.waypoints().equals(this.snapshot.waypoints());
			boolean stanceChanged = !updated.stanceName().equals(this.snapshot.stanceName());
			this.snapshot = updated;
			if (waypointsChanged || stanceChanged) {
				rebuildWidgets();
			}
		}
	}

	public void selectTab(Tab legacyTab) {
		if (legacyTab == Tab.ASK || legacyTab == Tab.JOURNAL) {
			selectTab(JournalUiTab.ID);
		} else {
			selectTab(OverviewUiTab.ID);
		}
	}

	public void selectTab(Identifier tabId) {
		if (tabId != null && !tabId.equals(this.activeTabId)) {
			this.activeTabId = tabId;
			this.tabSwitchNanos = System.nanoTime();
			rebuildWidgets();
		}
	}

	private List<CompanionUiTab> visibleTabs() {
		List<CompanionUiTab> all = CompanionUiTabRegistry.all();
		List<CompanionUiTab> out = new ArrayList<>(all.size());
		for (CompanionUiTab tab : all) {
			if (tab.isVisible(this)) {
				out.add(tab);
			}
		}
		return out;
	}

	private CompanionUiTab resolveActiveTab(List<CompanionUiTab> tabs) {
		for (CompanionUiTab tab : tabs) {
			if (tab.id().equals(activeTabId)) {
				return tab;
			}
		}
		if (!tabs.isEmpty()) {
			activeTabId = tabs.getFirst().id();
			return tabs.getFirst();
		}
		return null;
	}

	@Override
	protected void init() {
		panelW = Math.min(460, Math.max(360, this.width - 24));
		panelH = Math.min(256, Math.max(216, this.height - 32));
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;

		// Top bar: 3 instant stance buttons + close [X]
		CompanionStance activeStance = CompanionStance.fromName(snapshot.stanceName());
		int closeX = panelX + panelW - 24;
		int stanceW = 54;
		int stanceStartX = closeX - (stanceW * 3 + 12);
		int headerBtnY = panelY + 6;
		CompanionStance[] stances = CompanionStance.values();
		for (int i = 0; i < stances.length; i++) {
			CompanionStance st = stances[i];
			Component label = Component.translatable(st.translationKey());
			Component btnLabel = st == activeStance ? Component.literal("[" + label.getString() + "]") : label;
			addRenderableWidget(Button.builder(btnLabel, btn -> setStance(st))
					.bounds(stanceStartX + i * (stanceW + 3), headerBtnY, stanceW, 18)
					.build());
		}
		addRenderableWidget(Button.builder(Component.literal("✕"), btn -> onClose())
				.bounds(closeX, headerBtnY, 18, 18)
				.build());

		// Content area
		contentX = panelX + 8;
		contentY = panelY + 30;
		contentW = panelW - 16;
		contentH = panelH - 60;

		List<CompanionUiTab> tabs = visibleTabs();
		CompanionUiTab activeTab = resolveActiveTab(tabs);
		if (activeTab != null) {
			activeTab.buildWidgets(this, contentX, contentY, contentW, contentH);
		}

		// Bottom modular tab bar
		int tabY = panelY + panelH - 24;
		int tabX = panelX + 8;
		for (CompanionUiTab tab : tabs) {
			boolean selected = tab.id().equals(activeTabId);
			String rawTitle = tab.title().getString();
			Component btnText = selected ? Component.literal("★ " + rawTitle) : tab.title();
			int btnW = Math.max(66, this.font.width(btnText) + 14);
			addRenderableWidget(Button.builder(btnText, btn -> selectTab(tab.id()))
					.bounds(tabX, tabY, btnW, 18)
					.build());
			tabX += btnW + 4;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		float openT = SoulMateTheme.easeOutCubic((System.nanoTime() - openStartNanos) / (float) OPEN_ANIM_NANOS);
		float tabT = SoulMateTheme.easeOutCubic((System.nanoTime() - tabSwitchNanos) / (float) TAB_ANIM_NANOS);
		int slideOffset = Math.round((1.0f - openT) * 10.0f);

		g.fill(0, 0, this.width, this.height, SoulMateTheme.withAlpha(SoulMateTheme.BG_BACKDROP, openT));
		SoulMateTheme.drawFramedPanel(
				g, panelX, panelY + slideOffset, panelW, panelH,
				SoulMateTheme.withAlpha(SoulMateTheme.PANEL_BG, openT),
				SoulMateTheme.GOLD_DARK, true);

		// Header title
		g.text(this.font,
				"♥ SOULMATE • " + snapshot.profile().name(),
				panelX + 10, panelY + 11 + slideOffset, SoulMateTheme.GOLD_BRIGHT, false);

		List<CompanionUiTab> tabs = visibleTabs();
		CompanionUiTab activeTab = resolveActiveTab(tabs);
		if (activeTab != null) {
			activeTab.renderContent(
					g, this.font, this, contentX, contentY + slideOffset, contentW, contentH,
					mouseX, mouseY, Math.min(openT, tabT));
		}

		// Right-aligned bottom hint (Radial Wheel & native chat)
		Component hint = Component.translatable("screen.soulmate.menu.footer_hint", snapshot.profile().name());
		int hintW = this.font.width(hint);
		g.text(this.font, hint, panelX + panelW - hintW - 10, panelY + panelH - 19 + slideOffset,
				SoulMateTheme.TEXT_MUTED, false);

		super.extractRenderState(g, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// === CompanionUiContext ===
	@Override public CompanionUiSnapshot snapshot() { return snapshot; }
	@Override public Map<String, String> draftValues() { return draftValues; }
	@Override public void addWidget(AbstractWidget widget) { addRenderableWidget(widget); }

	@Override
	public void setStance(CompanionStance stance) {
		if (stance == null) {
			return;
		}
		if (ClientPlayNetworking.canSend(SetStanceC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new SetStanceC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, stance.serializedName()));
		}
		snapshot = new CompanionUiSnapshot(
				snapshot.entityId(), snapshot.profile(), snapshot.health(), snapshot.maxHealth(),
				snapshot.foodLevel(), snapshot.mood(), snapshot.trust(), snapshot.bondTier(),
				stance.serializedName(), snapshot.activeSummary(), snapshot.activeProgress(),
				snapshot.inventoryItemCount(), snapshot.homeSummary(), snapshot.favoriteFood(),
				snapshot.chestsCount(), snapshot.dangerZonesCount(), snapshot.milestonesCount(),
				snapshot.personalitySummary(), snapshot.waypoints(), snapshot.topFacts(),
				snapshot.equippedItems(), snapshot.bagPreviewItems(), snapshot.extraSections());
		rebuildWidgets();
	}

	@Override
	public void cancelOrder() {
		if (ClientPlayNetworking.canSend(CancelTaskC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new CancelTaskC2SPayload(SoulMateNetworking.PROTOCOL_VERSION));
		}
	}

	@Override
	public void openInventory() {
		if (ClientPlayNetworking.canSend(OpenInventoryC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new OpenInventoryC2SPayload(SoulMateNetworking.PROTOCOL_VERSION));
			onClose();
		}
	}

	@Override
	public void openCustomize() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(new OnboardingScreen(snapshot.profile()));
		}
	}

	@Override
	public void gotoWaypoint(String waypointName) {
		if (waypointName != null && !waypointName.isBlank() && ClientPlayNetworking.canSend(WaypointGotoC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new WaypointGotoC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, waypointName));
		}
	}

	@Override
	public void issueTask(Identifier taskId, Map<String, String> params) {
		if (ClientPlayNetworking.canSend(IssueTaskC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new IssueTaskC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, taskId, params));
		}
	}

	@Override
	public void submitRequest(Identifier requestId, Map<String, String> params) {
		if (ClientPlayNetworking.canSend(SubmitRequestC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new SubmitRequestC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, requestId, params));
		}
	}

	@Override
	public void requestRebuild() {
		rebuildWidgets();
	}

	@Override
	public void closeScreen() {
		onClose();
	}
}
