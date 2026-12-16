package com.soulmate.client.screen;

import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.client.ui.widget.SoulMateEditBox;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.dialogue.AiProviderAutoDetector;
import com.soulmate.core.dialogue.AiSecretResolver;
import com.soulmate.network.SaveApiKeyC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.UpdateConfigC2SPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * In-game 7-section SoulMateConfig v2 editor accessible via the header {@code [⚙]} button in {@code CompanionMenuScreen}.
 */
public final class CompanionConfigScreen extends Screen {
	private static final String[] SECTION_KEYS = {
			"screen.soulmate.config.sec.navigation",
			"screen.soulmate.config.sec.survival",
			"screen.soulmate.config.sec.progression",
			"screen.soulmate.config.sec.psyche",
			"screen.soulmate.config.sec.reactions",
			"screen.soulmate.config.sec.interactions",
			"screen.soulmate.config.sec.dialogue"
	};

	private final Screen parent;
	private int activeSection = 0;
	private SoulMateConfig draft;
	private SoulMateEditBox apiKeyInput;
	private String apiKeyDraft = "";
	private int apiBoxX, apiBoxY, apiBoxW;

	private int panelX, panelY, panelW, panelH;

	public CompanionConfigScreen(Screen parent) {
		super(Component.translatable("screen.soulmate.config.title"));
		this.parent = parent;
		this.draft = SoulMateConfig.current();
	}

	@Override
	protected void init() {
		panelW = Math.min(430, Math.max(300, this.width - 20));
		panelH = Math.min(244, Math.max(200, this.height - 20));
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;

		int sideW = 114;
		int bodyX = panelX + sideW + 12;
		int bodyW = panelW - sideW - 20;
		int bodyY = panelY + 30;

		// Left 7-section sidebar
		for (int i = 0; i < SECTION_KEYS.length; i++) {
			final int idx = i;
			addRenderableWidget(new SoulMateButton(
					panelX + 8, bodyY + i * 23, sideW, 20,
					Component.translatable(SECTION_KEYS[i]),
					SoulMateButton.Style.SECONDARY,
					b -> {
						this.activeSection = idx;
						rebuildWidgets();
					}).setSelected(i == activeSection));
		}

		// Right section toggles
		buildSectionRows(bodyX, bodyY, bodyW);

		// Bottom action bar: Reset + Save + Back
		int btnY = panelY + panelH - 25;
		addRenderableWidget(new SoulMateButton(
				bodyX, btnY, 72, 18,
				Component.translatable("screen.soulmate.config.reset"),
				SoulMateButton.Style.DANGER,
				b -> {
					this.draft = SoulMateConfig.DEFAULTS;
					rebuildWidgets();
				}));
		addRenderableWidget(new SoulMateButton(
				panelX + panelW - 144, btnY, 66, 18,
				Component.translatable("screen.soulmate.config.save"),
				SoulMateButton.Style.PRIMARY_GOLD,
				b -> {
					if (ClientPlayNetworking.canSend(UpdateConfigC2SPayload.TYPE)) {
						ClientPlayNetworking.send(new UpdateConfigC2SPayload(
								SoulMateNetworking.PROTOCOL_VERSION, draft.toJsonString()));
					}
					String trimmedKey = apiKeyDraft != null ? apiKeyDraft.trim() : "";
					if (!trimmedKey.isEmpty() && ClientPlayNetworking.canSend(SaveApiKeyC2SPayload.TYPE)) {
						ClientPlayNetworking.send(new SaveApiKeyC2SPayload(
								SoulMateNetworking.PROTOCOL_VERSION, trimmedKey));
						apiKeyDraft = "";
					}
					onClose();
				}));
		addRenderableWidget(new SoulMateButton(
				panelX + panelW - 74, btnY, 66, 18,
				Component.translatable("screen.soulmate.config.back"),
				SoulMateButton.Style.SECONDARY,
				b -> onClose()));
	}

	private void buildSectionRows(int x, int y, int w) {
		record ToggleRow(String key, boolean val, Runnable toggle) {}
		var nav = draft.navigation();
		var surv = draft.survivalAndSafety();
		var prog = draft.progressionAndCoop();
		var emo = draft.personalityAndEmotions();
		var react = draft.reactions();
		var inter = draft.interactionsAndAnim();
		var dlg = draft.dialogueAndNlu();

		List<ToggleRow> rows = switch (activeSection) {
			case 0 -> List.of(
					new ToggleRow("exploreSearchRadius (" + nav.exploreSearchRadius() + ")", nav.exploreSearchRadius() > 0, () ->
							draft = draft.withExploreSearchRadius(nav.exploreSearchRadius() > 0 ? 0 : 72))
			);
			case 1 -> List.of(
					new ToggleRow("autoSpawnOnJoin", surv.autoSpawnOnJoin(), () ->
							draft = new SoulMateConfig(nav, new SoulMateConfig.SurvivalAndSafetyConfig(
									!surv.autoSpawnOnJoin(), surv.hungerEnabled(), surv.autoArmorEnabled(), surv.ownerFriendlyFire(),
									surv.allowTerrainModification(), surv.respectMobGriefing(), surv.allowAutoContainerAccess(),
									surv.allowUnrememberedChestBorrowing(), surv.respawnCooldownTicks()),
									prog, emo, react, inter, dlg)),
					new ToggleRow("hungerEnabled", surv.hungerEnabled(), () ->
							draft = new SoulMateConfig(nav, new SoulMateConfig.SurvivalAndSafetyConfig(
									surv.autoSpawnOnJoin(), !surv.hungerEnabled(), surv.autoArmorEnabled(), surv.ownerFriendlyFire(),
									surv.allowTerrainModification(), surv.respectMobGriefing(), surv.allowAutoContainerAccess(),
									surv.allowUnrememberedChestBorrowing(), surv.respawnCooldownTicks()),
									prog, emo, react, inter, dlg)),
					new ToggleRow("autoArmorEnabled", surv.autoArmorEnabled(), () ->
							draft = new SoulMateConfig(nav, new SoulMateConfig.SurvivalAndSafetyConfig(
									surv.autoSpawnOnJoin(), surv.hungerEnabled(), !surv.autoArmorEnabled(), surv.ownerFriendlyFire(),
									surv.allowTerrainModification(), surv.respectMobGriefing(), surv.allowAutoContainerAccess(),
									surv.allowUnrememberedChestBorrowing(), surv.respawnCooldownTicks()),
									prog, emo, react, inter, dlg)),
					new ToggleRow("allowTerrainModification", surv.allowTerrainModification(), () ->
							draft = draft.withAllowTerrainModification(!surv.allowTerrainModification())),
					new ToggleRow("allowAutoContainerAccess", surv.allowAutoContainerAccess(), () ->
							draft = new SoulMateConfig(nav, new SoulMateConfig.SurvivalAndSafetyConfig(
									surv.autoSpawnOnJoin(), surv.hungerEnabled(), surv.autoArmorEnabled(), surv.ownerFriendlyFire(),
									surv.allowTerrainModification(), surv.respectMobGriefing(), !surv.allowAutoContainerAccess(),
									surv.allowUnrememberedChestBorrowing(), surv.respawnCooldownTicks()),
									prog, emo, react, inter, dlg))
			);
			case 2 -> List.of(
					new ToggleRow("zeroStartProgression", prog.zeroStartProgressionEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, new SoulMateConfig.ProgressionAndCoopConfig(
									!prog.zeroStartProgressionEnabled(), prog.observationalXpMultiplier(), prog.practiceXpMultiplier(),
									prog.showLearningMoments(), prog.proactiveCoopEnabled(), prog.proactiveCoopInFollowStance(),
									prog.proactiveEngagementThreshold(), prog.homeDiscoveryEnabled(), prog.homeComfortRoutinesEnabled()),
									emo, react, inter, dlg)),
					new ToggleRow("proactiveCoopEnabled", prog.proactiveCoopEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, new SoulMateConfig.ProgressionAndCoopConfig(
									prog.zeroStartProgressionEnabled(), prog.observationalXpMultiplier(), prog.practiceXpMultiplier(),
									prog.showLearningMoments(), !prog.proactiveCoopEnabled(), prog.proactiveCoopInFollowStance(),
									prog.proactiveEngagementThreshold(), prog.homeDiscoveryEnabled(), prog.homeComfortRoutinesEnabled()),
									emo, react, inter, dlg)),
					new ToggleRow("homeDiscoveryEnabled", prog.homeDiscoveryEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, new SoulMateConfig.ProgressionAndCoopConfig(
									prog.zeroStartProgressionEnabled(), prog.observationalXpMultiplier(), prog.practiceXpMultiplier(),
									prog.showLearningMoments(), prog.proactiveCoopEnabled(), prog.proactiveCoopInFollowStance(),
									prog.proactiveEngagementThreshold(), !prog.homeDiscoveryEnabled(), prog.homeComfortRoutinesEnabled()),
									emo, react, inter, dlg)),
					new ToggleRow("homeComfortRoutines", prog.homeComfortRoutinesEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, new SoulMateConfig.ProgressionAndCoopConfig(
									prog.zeroStartProgressionEnabled(), prog.observationalXpMultiplier(), prog.practiceXpMultiplier(),
									prog.showLearningMoments(), prog.proactiveCoopEnabled(), prog.proactiveCoopInFollowStance(),
									prog.proactiveEngagementThreshold(), prog.homeDiscoveryEnabled(), !prog.homeComfortRoutinesEnabled()),
									emo, react, inter, dlg))
			);
			case 3 -> List.of(
					new ToggleRow("emotionsEnabled", emo.emotionsEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, prog, new SoulMateConfig.PersonalityAndEmotionsConfig(
									!emo.emotionsEnabled(), emo.personalityDriftRate(), emo.emotionDecayMultiplier(),
									emo.allowEmotionalOrderRefusals(), emo.burnoutDepressionEnabled()),
									react, inter, dlg)),
					new ToggleRow("allowEmotionalOrderRefusals", emo.allowEmotionalOrderRefusals(), () ->
							draft = new SoulMateConfig(nav, surv, prog, new SoulMateConfig.PersonalityAndEmotionsConfig(
									emo.emotionsEnabled(), emo.personalityDriftRate(), emo.emotionDecayMultiplier(),
									!emo.allowEmotionalOrderRefusals(), emo.burnoutDepressionEnabled()),
									react, inter, dlg)),
					new ToggleRow("burnoutDepressionEnabled", emo.burnoutDepressionEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, prog, new SoulMateConfig.PersonalityAndEmotionsConfig(
									emo.emotionsEnabled(), emo.personalityDriftRate(), emo.emotionDecayMultiplier(),
									emo.allowEmotionalOrderRefusals(), !emo.burnoutDepressionEnabled()),
									react, inter, dlg))
			);
			case 4 -> List.of(
					new ToggleRow("environmentReactions", react.environmentReactionsEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, prog, emo, new SoulMateConfig.ReactionsConfig(
									!react.environmentReactionsEnabled(), react.playerReactionsEnabled(), react.reactionFrequencyMultiplier(),
									react.reactionGlobalVisualCooldownTicks(), react.reactionGlobalVoiceCooldownTicks(),
									react.reactionGlobalChatCooldownTicks(), react.reactionThoughtDelivery()),
									inter, dlg)),
					new ToggleRow("playerReactions", react.playerReactionsEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, prog, emo, new SoulMateConfig.ReactionsConfig(
									react.environmentReactionsEnabled(), !react.playerReactionsEnabled(), react.reactionFrequencyMultiplier(),
									react.reactionGlobalVisualCooldownTicks(), react.reactionGlobalVoiceCooldownTicks(),
									react.reactionGlobalChatCooldownTicks(), react.reactionThoughtDelivery()),
									inter, dlg))
			);
			case 5 -> List.of(
					new ToggleRow("tactileLmbInteractions", inter.tactileLmbInteractionsEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, prog, emo, react, new SoulMateConfig.InteractionsAndAnimConfig(
									!inter.tactileLmbInteractionsEnabled(), inter.tactileRequireEmptyHand(),
									inter.miniCutscenesEnabled(), inter.proceduralAnimationsEnabled()),
									dlg)),
					new ToggleRow("miniCutscenesEnabled", inter.miniCutscenesEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, prog, emo, react, new SoulMateConfig.InteractionsAndAnimConfig(
									inter.tactileLmbInteractionsEnabled(), inter.tactileRequireEmptyHand(),
									!inter.miniCutscenesEnabled(), inter.proceduralAnimationsEnabled()),
									dlg)),
					new ToggleRow("proceduralAnimations", inter.proceduralAnimationsEnabled(), () ->
							draft = new SoulMateConfig(nav, surv, prog, emo, react, new SoulMateConfig.InteractionsAndAnimConfig(
									inter.tactileLmbInteractionsEnabled(), inter.tactileRequireEmptyHand(),
									inter.miniCutscenesEnabled(), !inter.proceduralAnimationsEnabled()),
									dlg))
			);
			default -> List.of(
					new ToggleRow("nluLocalFirstForCommands", dlg.nluLocalFirstForCommands(), () ->
							draft = new SoulMateConfig(nav, surv, prog, emo, react, inter,
									new SoulMateConfig.DialogueAndNluConfig(
											dlg.aiMode(), !dlg.nluLocalFirstForCommands(), dlg.nluFuzzyTypoTolerance(),
											dlg.aiLocalEndpoint(), dlg.aiLocalModel(), dlg.aiApiEndpoint(), dlg.aiApiModel(),
											dlg.aiTimeoutSeconds(), dlg.aiMaxTokens(), dlg.aiHistoryTurns()))),
					new ToggleRow("nluFuzzyTypoTolerance", dlg.nluFuzzyTypoTolerance(), () ->
							draft = new SoulMateConfig(nav, surv, prog, emo, react, inter,
									new SoulMateConfig.DialogueAndNluConfig(
											dlg.aiMode(), dlg.nluLocalFirstForCommands(), !dlg.nluFuzzyTypoTolerance(),
											dlg.aiLocalEndpoint(), dlg.aiLocalModel(), dlg.aiApiEndpoint(), dlg.aiApiModel(),
											dlg.aiTimeoutSeconds(), dlg.aiMaxTokens(), dlg.aiHistoryTurns())))
			);
		};

		int rowStartY = y;
		if (activeSection == 6) {
			// Explicit 3-way switcher: [API] | [LLM] | [Offline] (Offline is always last fallback)
			String curMode = dlg.aiMode() != null ? dlg.aiMode().toLowerCase() : "auto";
			int segGap = 4;
			int segW = (w - segGap * 2) / 3;
			addRenderableWidget(new SoulMateButton(
					x, y, segW, 20,
					Component.translatable("screen.soulmate.ai.mode.api"),
					("api".equals(curMode) || "auto".equals(curMode)) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> { draft = draft.withAiMode("api"); rebuildWidgets(); }));
			addRenderableWidget(new SoulMateButton(
					x + segW + segGap, y, segW, 20,
					Component.translatable("screen.soulmate.ai.mode.local"),
					"local".equals(curMode) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> { draft = draft.withAiMode("local"); rebuildWidgets(); }));
			addRenderableWidget(new SoulMateButton(
					x + (segW + segGap) * 2, y, w - (segW + segGap) * 2, 20,
					Component.translatable("screen.soulmate.ai.mode.offline"),
					"offline".equals(curMode) ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> { draft = draft.withAiMode("offline"); rebuildWidgets(); }));
			rowStartY = y + 24;
		}

		for (int i = 0; i < rows.size(); i++) {
			ToggleRow r = rows.get(i);
			Component label = Component.literal(r.key + ": " + (r.val ? "ON" : "OFF"));
			addRenderableWidget(new SoulMateButton(
					x, rowStartY + i * 24, w, 20, label,
					r.val ? SoulMateButton.Style.PRIMARY_GOLD : SoulMateButton.Style.SECONDARY,
					b -> {
						r.toggle.run();
						rebuildWidgets();
					}));
		}

		apiKeyInput = null;
		if (activeSection == 6) {
			apiBoxX = x;
			apiBoxY = rowStartY + rows.size() * 24 + 14;
			apiBoxW = w;
			apiKeyInput = new SoulMateEditBox(this.font, apiBoxX, apiBoxY, apiBoxW, 18,
					Component.translatable("screen.soulmate.config.api_key_label"));
			apiKeyInput.setMaxLength(256);
			apiKeyInput.setHint(Component.translatable("screen.soulmate.config.api_key_hint"));
			apiKeyInput.setValue(apiKeyDraft);
			apiKeyInput.setResponder(val -> {
				this.apiKeyDraft = val;
				AiProviderAutoDetector.detect(val).ifPresent(det ->
						this.draft = this.draft.withAiApiProvider("api", det.endpointUrl(), det.defaultModel()));
			});
			addRenderableWidget(apiKeyInput);

			int actionY = apiBoxY + 34;
			int half = (w - 6) / 2;
			addRenderableWidget(new SoulMateButton(
					apiBoxX, actionY, half, 18,
					Component.translatable("screen.soulmate.config.api_key_apply"),
					SoulMateButton.Style.PRIMARY_GOLD,
					b -> {
						String key = apiKeyDraft != null ? apiKeyDraft.trim() : "";
						if (!key.isEmpty() && ClientPlayNetworking.canSend(SaveApiKeyC2SPayload.TYPE)) {
							ClientPlayNetworking.send(new SaveApiKeyC2SPayload(
									SoulMateNetworking.PROTOCOL_VERSION, key));
							apiKeyDraft = "";
							rebuildWidgets();
						}
					}));
			addRenderableWidget(new SoulMateButton(
					apiBoxX + half + 6, actionY, w - half - 6, 18,
					Component.translatable("screen.soulmate.config.api_key_clear"),
					SoulMateButton.Style.DANGER,
					b -> {
						apiKeyDraft = "";
						if (ClientPlayNetworking.canSend(SaveApiKeyC2SPayload.TYPE)) {
							ClientPlayNetworking.send(new SaveApiKeyC2SPayload(
									SoulMateNetworking.PROTOCOL_VERSION, ""));
						}
						draft = draft.withAiMode("auto");
						rebuildWidgets();
					}));
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(0, 0, this.width, this.height, SoulMateTheme.BG_BACKDROP);
		SoulMateTheme.drawFramedPanel(g, panelX, panelY, panelW, panelH, SoulMateTheme.PANEL_BG, SoulMateTheme.GOLD_DARK, true);
		g.text(this.font, Component.translatable("screen.soulmate.config.title"),
				panelX + 10, panelY + 10, SoulMateTheme.GOLD_BRIGHT, false);
		super.extractRenderState(g, mouseX, mouseY, partialTick);

		if (activeSection == 6 && apiKeyInput != null) {
			g.text(this.font, Component.translatable("screen.soulmate.config.api_key_label"),
					apiBoxX, apiBoxY - 11, SoulMateTheme.GOLD, false);
			String typed = apiKeyDraft != null ? apiKeyDraft.trim() : "";
			Component statusLine;
			int statusColor;
			if (!typed.isEmpty()) {
				var detOpt = AiProviderAutoDetector.detect(typed);
				if (detOpt.isPresent()) {
					var det = detOpt.get();
					statusLine = Component.translatable("screen.soulmate.config.api_detected", det.displayName(), det.defaultModel());
					statusColor = SoulMateTheme.ACCENT_GREEN;
				} else {
					statusLine = Component.translatable("screen.soulmate.config.api_custom", draft.aiApiModel());
					statusColor = SoulMateTheme.ACCENT_CYAN;
				}
			} else if (AiSecretResolver.resolveApiKey().isPresent()) {
				statusLine = Component.translatable("screen.soulmate.config.api_saved", draft.aiApiModel());
				statusColor = SoulMateTheme.ACCENT_GREEN;
			} else {
				statusLine = Component.translatable("screen.soulmate.config.api_none");
				statusColor = SoulMateTheme.TEXT_MUTED;
			}
			g.text(this.font, this.font.plainSubstrByWidth(statusLine.getString(), apiBoxW),
					apiBoxX, apiBoxY + 22, statusColor, false);
		}
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(parent);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
