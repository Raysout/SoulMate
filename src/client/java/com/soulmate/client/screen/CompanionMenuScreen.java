package com.soulmate.client.screen;

import com.soulmate.api.mind.CompanionStance;
import com.soulmate.client.ui.CompanionUiContext;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.CompanionUiTabRegistry;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.tabs.JournalUiTab;
import com.soulmate.client.ui.tabs.OverviewUiTab;
import com.soulmate.client.ui.widget.SoulMateButton;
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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thin, smoothly animated Variant 1 Tab-Host for SoulMate's Main Companion Menu.
 * Uses dynamic stance &amp; tab widths (zero ru_ru clipping), Dark Deepslate + Warm Gold widgets,
 * and synchronized {@code g.pose()} open slide-in animations.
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
	private int tabPageOffset = 0;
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
	private int stanceStartX;
	private int tabEndX;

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
			boolean summaryChanged = !updated.activeSummary().equals(this.snapshot.activeSummary());
			boolean extrasChanged = !updated.extraSections().equals(this.snapshot.extraSections());
			this.snapshot = updated;
			if (waypointsChanged || stanceChanged || summaryChanged || extrasChanged) {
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
		panelW = Math.min(456, Math.max(300, this.width - 16));
		if (panelW > this.width - 8) {
			panelW = Math.max(240, this.width - 8);
		}
		panelH = Math.min(252, Math.max(212, this.height - 16));
		if (panelH > this.height - 8) {
			panelH = Math.max(196, this.height - 8);
		}
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;

		// Top bar: dynamically sized stance buttons (zero ru_ru clipping) + close [✕]
		CompanionStance activeStance = CompanionStance.fromName(snapshot.stanceName());
		int closeX = panelX + panelW - 24;
		int headerBtnY = panelY + 6;
		CompanionStance[] stances = CompanionStance.values();
		int[] stanceWidths = new int[stances.length];
		int totalStanceW = 0;
		for (int i = 0; i < stances.length; i++) {
			Component label = Component.translatable(stances[i].translationKey());
			stanceWidths[i] = Math.max(44, this.font.width(label) + 12);
			totalStanceW += stanceWidths[i] + 3;
		}
		stanceStartX = closeX - totalStanceW - 45;
		addRenderableWidget(new SoulMateButton(
				stanceStartX, headerBtnY, 18, 18, Component.literal("✦"), SoulMateButton.Style.PRIMARY_GOLD,
				btn -> {
					if (this.minecraft != null) {
						this.minecraft.gui.setScreen(new CompanionSkillTreeScreen(snapshot, this));
					}
				}));
		addRenderableWidget(new SoulMateButton(
				stanceStartX + 21, headerBtnY, 18, 18, Component.literal("⚙"), SoulMateButton.Style.SECONDARY,
				btn -> {
					if (this.minecraft != null) {
						this.minecraft.gui.setScreen(new CompanionConfigScreen(this));
					}
				}));
		int curX = stanceStartX + 42;
		for (int i = 0; i < stances.length; i++) {
			CompanionStance st = stances[i];
			Component label = Component.translatable(st.translationKey());
			addRenderableWidget(new SoulMateButton(
					curX, headerBtnY, stanceWidths[i], 18, label, SoulMateButton.Style.SECONDARY, btn -> setStance(st))
					.setSelected(st == activeStance));
			curX += stanceWidths[i] + 3;
		}
		addRenderableWidget(new SoulMateButton(
				closeX, headerBtnY, 18, 18, Component.literal("✕"), SoulMateButton.Style.GHOST_ICON, btn -> onClose()));

		// Content area
		contentX = panelX + 8;
		contentY = panelY + 29;
		contentW = panelW - 16;
		contentH = panelH - 58;

		List<CompanionUiTab> tabs = visibleTabs();
		CompanionUiTab activeTab = resolveActiveTab(tabs);
		if (activeTab != null) {
			activeTab.buildWidgets(this, contentX, contentY, contentW, contentH);
		}

		// Bottom modular tab bar with automatic ◀ / ▶ overflow pager guard
		int tabY = panelY + panelH - 23;
		int maxTabsW = panelW - 16;
		int[] tabWidths = new int[tabs.size()];
		int totalTabsW = 0;
		for (int i = 0; i < tabs.size(); i++) {
			tabWidths[i] = Math.max(50, this.font.width(tabs.get(i).title()) + 12);
			totalTabsW += tabWidths[i] + 4;
		}
		boolean needsPager = totalTabsW > maxTabsW && tabs.size() > 1;
		int tabX = panelX + 8;
		int rightLimit = panelX + panelW - 8;
		if (needsPager) {
			tabPageOffset = Math.max(0, Math.min(tabs.size() - 1, tabPageOffset));
			addRenderableWidget(new SoulMateButton(
					tabX, tabY, 16, 18, Component.literal("◀"), SoulMateButton.Style.SECONDARY,
					b -> {
						if (tabPageOffset > 0) {
							tabPageOffset--;
							rebuildWidgets();
						}
					}));
			tabX += 19;
			rightLimit -= 19;
		} else {
			tabPageOffset = 0;
		}
		int lastShown = tabPageOffset;
		for (int i = tabPageOffset; i < tabs.size(); i++) {
			CompanionUiTab tab = tabs.get(i);
			int btnW = tabWidths[i];
			if (needsPager && tabX + btnW > rightLimit && i > tabPageOffset) {
				break;
			}
			boolean selected = tab.id().equals(activeTabId);
			addRenderableWidget(new SoulMateButton(
					tabX, tabY, btnW, 18, tab.title(), SoulMateButton.Style.TAB, btn -> selectTab(tab.id()))
					.setSelected(selected));
			tabX += btnW + 4;
			lastShown = i;
		}
		if (needsPager) {
			final int nextStart = Math.min(tabs.size() - 1, lastShown + 1);
			addRenderableWidget(new SoulMateButton(
					panelX + panelW - 24, tabY, 16, 18, Component.literal("▶"), SoulMateButton.Style.SECONDARY,
					b -> {
						if (tabPageOffset < nextStart) {
							tabPageOffset++;
							rebuildWidgets();
						}
					}));
			tabEndX = panelX + panelW - 4;
		} else {
			tabEndX = tabX;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		float openT = SoulMateTheme.easeOutCubic((System.nanoTime() - openStartNanos) / (float) OPEN_ANIM_NANOS);
		float tabT = SoulMateTheme.easeOutCubic((System.nanoTime() - tabSwitchNanos) / (float) TAB_ANIM_NANOS);
		int slideOffset = Math.round((1.0f - openT) * 8.0f);

		g.fill(0, 0, this.width, this.height, SoulMateTheme.withAlpha(SoulMateTheme.BG_BACKDROP, openT));

		g.pose().pushMatrix();
		if (slideOffset != 0) {
			g.pose().translate(0.0f, slideOffset);
		}

		SoulMateTheme.drawFramedPanel(
				g, panelX, panelY, panelW, panelH,
				SoulMateTheme.withAlpha(SoulMateTheme.PANEL_BG, openT),
				SoulMateTheme.GOLD_DARK, true);

		// Header title (safely clamped before stance buttons)
		String rawTitle = "♥ SOULMATE • " + snapshot.profile().name();
		int maxTitleW = Math.max(40, stanceStartX - (panelX + 16));
		g.text(this.font, this.font.plainSubstrByWidth(rawTitle, maxTitleW),
				panelX + 10, panelY + 11, SoulMateTheme.GOLD_BRIGHT, false);

		List<CompanionUiTab> tabs = visibleTabs();
		CompanionUiTab activeTab = resolveActiveTab(tabs);
		if (activeTab != null) {
			activeTab.renderContent(
					g, this.font, this, contentX, contentY, contentW, contentH,
					mouseX, mouseY - slideOffset, Math.min(openT, tabT));
		}

		// Right-aligned bottom hint only if space permits without touching tabs
		Component hint = Component.translatable("screen.soulmate.menu.footer_hint", snapshot.profile().name());
		int hintW = this.font.width(hint);
		int hintX = panelX + panelW - hintW - 10;
		if (hintX >= tabEndX + 6) {
			g.text(this.font, hint, hintX, panelY + panelH - 18, SoulMateTheme.TEXT_MUTED, false);
		}

		super.extractRenderState(g, mouseX, mouseY - slideOffset, partialTick);
		g.pose().popMatrix();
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
