package com.soulmate.client.screen;

import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.appearance.SkinRef;
import com.soulmate.api.appearance.SkinSource;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.client.audio.CustomVoiceAudioPlayer;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.client.ui.CompanionClientResolver;
import com.soulmate.client.ui.CompanionUiFormatters;
import com.soulmate.client.ui.SoulMateTheme;
import com.soulmate.client.ui.widget.SoulMateButton;
import com.soulmate.client.ui.widget.SoulMateEditBox;
import com.soulmate.compat.gender.WildfireGenderCompat;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.audio.SoulMateSounds;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.skin.SkinValidator;
import com.soulmate.network.DismissCompanionC2SPayload;
import com.soulmate.network.SaveProfileC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.UploadSkinC2SPayload;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;
import java.util.List;

/**
 * Companion setup / customization screen (Onboarding UI).
 * Dynamically populates genders, voice packs (including custom packs from config/soulmate/voices/),
 * and skin sources directly from registries.
 */
public final class OnboardingScreen extends Screen {
	private final ProfileComponent initialProfile;

	private List<GenderProfile> genders;
	private List<VoicePack> voicePacks;
	private List<SkinSource> skinSources;

	private int genderIndex = 0;
	private int voiceIndex = 0;
	private int skinSourceIndex = 0;
	private int presetIndex = 0;
	private SkinModelType skinModelType;

	private String draftName;
	private String draftSkinInput = "";
	private String statusMessage = "";
	private int statusColor = 0xFFA0E0A0;

	private EditBox nameBox;
	private EditBox skinInputBox;
	private Button genderButton;
	private Button genderCompatButton;
	private Button voiceButton;
	private Button skinSourceButton;
	private Button skinModelButton;
	private Button presetButton;
	private SoulMateButton dismissButton;
	private boolean confirmDismissArmed = false;
	private long confirmDismissExpiresAtMs = 0L;
	private final long openStartNanos = System.nanoTime();
	private int panelX;
	private int panelY;
	private int panelW;
	private int panelH;
	private int previewX;
	private int previewY;
	private int previewW;
	private int previewH;

	public OnboardingScreen(ProfileComponent initialProfile) {
		super(Component.translatable("screen.soulmate.onboarding.title"));
		this.initialProfile = initialProfile != null ? initialProfile : ProfileComponent.DEFAULT_UNCONFIGURED;
		this.draftName = this.initialProfile.name();
		this.skinModelType = this.initialProfile.skinRef().modelType();
		reloadLists(true);
	}

	private void reloadLists(boolean matchInitial) {
		SoulMateRegistriesImpl reg = SoulMateRegistriesImpl.instance();
		this.genders = reg.genderProfiles().all();
		this.voicePacks = reg.voicePacks().all();
		this.skinSources = reg.skinSources().all();

		if (matchInitial) {
			for (int i = 0; i < genders.size(); i++) {
				if (genders.get(i).id().equals(initialProfile.genderId())) {
					genderIndex = i;
					break;
				}
			}
			for (int i = 0; i < voicePacks.size(); i++) {
				if (voicePacks.get(i).id().equals(initialProfile.voicePackId())) {
					voiceIndex = i;
					break;
				}
			}
			for (int i = 0; i < skinSources.size(); i++) {
				if (skinSources.get(i).id().equals(initialProfile.skinRef().sourceId())) {
					skinSourceIndex = i;
					break;
				}
			}
			int pIdx = AsyncSkinManager.PRESET_NAMES.indexOf(initialProfile.skinRef().value());
			presetIndex = pIdx >= 0 ? pIdx : 0;
			if (!ProfileComponent.SKIN_SOURCE_PRESET.equals(initialProfile.skinRef().sourceId())) {
				draftSkinInput = initialProfile.skinRef().value();
			}
		} else {
			genderIndex = Math.min(genderIndex, Math.max(0, genders.size() - 1));
			voiceIndex = Math.min(voiceIndex, Math.max(0, voicePacks.size() - 1));
			skinSourceIndex = Math.min(skinSourceIndex, Math.max(0, skinSources.size() - 1));
		}
	}

	@Override
	protected void init() {
		panelW = Math.min(368, Math.max(300, this.width - 16));
		panelH = 204;
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;

		previewW = 96;
		previewH = panelH - 36;
		previewX = panelX + 10;
		previewY = panelY + 26;

		int formX = previewX + previewW + 10;
		int formW = panelX + panelW - formX - 10;
		int y = panelY + 26;

		// Row 1: Companion name (full width)
		this.nameBox = new SoulMateEditBox(this.font, formX, y, formW, 20, Component.translatable("screen.soulmate.onboarding.name"));
		this.nameBox.setMaxLength(ProfileComponent.MAX_NAME_LENGTH);
		this.nameBox.setValue(draftName);
		this.nameBox.setResponder(val -> this.draftName = val);
		addRenderableWidget(this.nameBox);
		y += 26;

		// Row 2: Gender (50%) + Skin Model (50%)
		int halfW = (formW - 4) / 2;
		this.genderButton = addRenderableWidget(new SoulMateButton(
				formX, y, halfW, 20, genderLabel(), SoulMateButton.Style.SECONDARY, btn -> cycleGender()));
		this.genderCompatButton = null;
		this.skinModelButton = addRenderableWidget(new SoulMateButton(
				formX + halfW + 4, y, formW - halfW - 4, 20, skinModelLabel(), SoulMateButton.Style.SECONDARY, btn -> toggleSkinModel()));
		y += 24;

		// Row 3: Voice Pack (full width — zero clipping)
		this.voiceButton = addRenderableWidget(new SoulMateButton(
				formX, y, formW, 20, voiceLabel(), SoulMateButton.Style.SECONDARY, btn -> cycleVoice()));
		y += 24;

		// Row 4: Skin Source (full width — zero clipping)
		this.skinSourceButton = addRenderableWidget(new SoulMateButton(
				formX, y, formW, 20, skinSourceLabel(), SoulMateButton.Style.SECONDARY, btn -> cycleSkinSource()));
		y += 24;

		// Row 5: Preset selector or Skin Input (full width)
		this.presetButton = addRenderableWidget(new SoulMateButton(
				formX, y, formW, 20, presetLabel(), SoulMateButton.Style.SECONDARY, btn -> cyclePreset()));
		this.skinInputBox = new SoulMateEditBox(this.font, formX, y, formW, 20, Component.translatable("screen.soulmate.onboarding.skin_input"));
		this.skinInputBox.setMaxLength(260);
		this.skinInputBox.setValue(draftSkinInput);
		this.skinInputBox.setResponder(val -> this.draftSkinInput = val);
		addRenderableWidget(this.skinInputBox);
		updateSkinInputVisibility();
		y += 28;

		// Row 6: Save (62%) + Cancel/Dismiss (38%)
		int cancelW = Math.round(formW * 0.38f);
		int saveW = formW - cancelW - 4;
		addRenderableWidget(new SoulMateButton(
				formX, y, saveW, 22, Component.translatable("screen.soulmate.onboarding.save"),
				SoulMateButton.Style.PRIMARY_GOLD, btn -> saveAndClose()));
		if (initialProfile.configured()) {
			this.dismissButton = addRenderableWidget(new SoulMateButton(
					formX + saveW + 4, y, cancelW, 22,
					Component.translatable("screen.soulmate.onboarding.cancel"),
					SoulMateButton.Style.SECONDARY, btn -> this.onClose()));
		} else {
			this.dismissButton = addRenderableWidget(new SoulMateButton(
					formX + saveW + 4, y, cancelW, 22,
					Component.translatable("screen.soulmate.onboarding.dismiss"),
					SoulMateButton.Style.DANGER, btn -> dismissAndClose()));
		}

		setInitialFocus(this.nameBox);
	}

	private void dismissAndClose() {
		long nowMs = System.currentTimeMillis();
		if (!confirmDismissArmed || nowMs > confirmDismissExpiresAtMs) {
			confirmDismissArmed = true;
			confirmDismissExpiresAtMs = nowMs + 5000L;
			if (this.dismissButton != null) {
				this.dismissButton.setMessage(Component.translatable("screen.soulmate.onboarding.dismiss_confirm"));
			}
			return;
		}
		confirmDismissArmed = false;
		if (ClientPlayNetworking.canSend(DismissCompanionC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new DismissCompanionC2SPayload(SoulMateNetworking.PROTOCOL_VERSION));
		}
		this.onClose();
	}

	private void cycleGender() {
		genderIndex = (genderIndex + 1) % genders.size();
		GenderProfile selected = genders.get(genderIndex);
		this.skinModelType = selected.defaultSkinModel();
		for (int i = 0; i < voicePacks.size(); i++) {
			if (voicePacks.get(i).id().equals(selected.defaultVoicePackId())) {
				voiceIndex = i;
				break;
			}
		}
		genderButton.setMessage(genderLabel());
		if (genderCompatButton != null) {
			genderCompatButton.active = selected.femaleModel();
		}
		voiceButton.setMessage(voiceLabel());
		skinModelButton.setMessage(skinModelLabel());
	}

	private void cycleVoice() {
		if (voicePacks.isEmpty()) {
			return;
		}
		voiceIndex = (voiceIndex + 1) % voicePacks.size();
		voiceButton.setMessage(voiceLabel());
	}

	private void testVoice() {
		if (voicePacks.isEmpty()) {
			return;
		}
		VoicePack pack = voicePacks.get(voiceIndex);
		GenderProfile gender = genders.get(genderIndex);
		Identifier fallback = gender.femaleModel()
				? SoulMateSounds.FEMALE_VOICE_IDS.get(VoiceEvent.GREETING)
				: SoulMateSounds.MALE_VOICE_IDS.get(VoiceEvent.GREETING);
		Identifier soundId = pack.soundFor(VoiceEvent.GREETING).orElse(fallback);
		CustomVoiceAudioPlayer.playUiPreview(pack.id(), VoiceEvent.GREETING, pack.userCustomPack() ? fallback : soundId);
	}

	private void reloadCustomVoices() {
		int found = CustomVoicePackLoader.scanAndRegister(
				SoulMateMod.customVoicesDir(), SoulMateRegistriesImpl.instance().voicePacks());
		reloadLists(false);
		voiceButton.setMessage(voiceLabel());
		statusColor = 0xFFA0E0A0;
		statusMessage = Component.translatable("screen.soulmate.onboarding.voices_reloaded", Integer.toString(found)).getString();
	}

	private void cycleSkinSource() {
		skinSourceIndex = (skinSourceIndex + 1) % skinSources.size();
		skinSourceButton.setMessage(skinSourceLabel());
		updateSkinInputVisibility();
	}

	private void toggleSkinModel() {
		skinModelType = skinModelType.isSlim() ? SkinModelType.WIDE : SkinModelType.SLIM;
		skinModelButton.setMessage(skinModelLabel());
	}

	private void cyclePreset() {
		presetIndex = (presetIndex + 1) % AsyncSkinManager.PRESET_NAMES.size();
		String preset = AsyncSkinManager.PRESET_NAMES.get(presetIndex);
		if ("alex".equals(preset) || "ari".equals(preset)) {
			skinModelType = SkinModelType.SLIM;
		} else {
			skinModelType = SkinModelType.WIDE;
		}
		presetButton.setMessage(presetLabel());
		skinModelButton.setMessage(skinModelLabel());
	}

	private void updateSkinInputVisibility() {
		SkinSource source = skinSources.get(skinSourceIndex);
		boolean needsInput = source.requiresTextInput();
		this.presetButton.visible = !needsInput;
		this.skinInputBox.visible = needsInput;
	}

	private void saveAndClose() {
		GenderProfile gender = genders.get(genderIndex);
		VoicePack voice = voicePacks.get(voiceIndex);
		SkinSource source = skinSources.get(skinSourceIndex);

		String skinValue;
		SkinModelType chosenModel = this.skinModelType;

		if (ProfileComponent.SKIN_SOURCE_PRESET.equals(source.id())) {
			skinValue = AsyncSkinManager.PRESET_NAMES.get(presetIndex);
		} else if (ProfileComponent.SKIN_SOURCE_FILE.equals(source.id())) {
			String rawPath = draftSkinInput.trim().replace("\"", "");
			if (SkinValidator.isValidSha256Hex(rawPath)) {
				skinValue = rawPath;
			} else {
				statusColor = 0xFFE0E080;
				statusMessage = "Validating & uploading skin...";
				AsyncSkinManager.loadLocalFileAsync(
						Path.of(rawPath),
						validated -> {
							AsyncSkinManager.onSkinDataReceived(validated.sha256Hex(), validated.pngBytes());
							if (ClientPlayNetworking.canSend(UploadSkinC2SPayload.TYPE)) {
								ClientPlayNetworking.send(new UploadSkinC2SPayload(
										SoulMateNetworking.PROTOCOL_VERSION, validated.pngBytes()));
							}
							sendProfileAndClose(gender, voice, source, validated.sha256Hex(), validated.detectedModel());
						},
						this::setError);
				return;
			}
		} else {
			skinValue = draftSkinInput.trim();
			if (skinValue.isEmpty()) {
				setError("Enter a Minecraft username or switch to Preset.");
				return;
			}
		}

		sendProfileAndClose(gender, voice, source, skinValue, chosenModel);
	}

	private void sendProfileAndClose(
			GenderProfile gender,
			VoicePack voice,
			SkinSource source,
			String skinValue,
			SkinModelType chosenModel) {
		ProfileComponent updated = new ProfileComponent(
				draftName,
				gender.id(),
				voice.id(),
				new SkinRef(source.id(), skinValue, chosenModel),
				true);

		if (ClientPlayNetworking.canSend(SaveProfileC2SPayload.TYPE)) {
			ClientPlayNetworking.send(new SaveProfileC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, updated));
		}
		onClose();
	}

	private void setError(String msg) {
		this.statusColor = 0xFFFF7070;
		this.statusMessage = msg != null ? msg : "Invalid input";
	}

	private Component genderLabel() {
		GenderProfile g = genders.get(genderIndex);
		ProfileComponent dummy = new ProfileComponent(draftName, g.id(), voicePacks.get(voiceIndex).id(),
				initialProfile.skinRef(), true);
		return Component.translatable("screen.soulmate.onboarding.gender", CompanionUiFormatters.genderDisplay(dummy));
	}

	private Component voiceLabel() {
		return Component.translatable("screen.soulmate.onboarding.voice",
				CompanionUiFormatters.voicePackDisplay(voicePacks.get(voiceIndex).id()));
	}

	private Component skinSourceLabel() {
		return Component.translatable("screen.soulmate.onboarding.skin_source",
				CompanionUiFormatters.skinSourceDisplay(skinSources.get(skinSourceIndex).id()));
	}

	private Component skinModelLabel() {
		return Component.translatable("screen.soulmate.onboarding.skin_model",
				CompanionUiFormatters.skinModelDisplay(skinModelType));
	}

	private Component presetLabel() {
		return Component.translatable("screen.soulmate.onboarding.skin_preset", AsyncSkinManager.PRESET_NAMES.get(presetIndex));
	}

	private SkinRef currentDraftSkinRef() {
		SkinSource source = skinSources.get(skinSourceIndex);
		String val = ProfileComponent.SKIN_SOURCE_PRESET.equals(source.id())
				? AsyncSkinManager.PRESET_NAMES.get(presetIndex)
				: draftSkinInput.trim();
		return new SkinRef(source.id(), val, skinModelType);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		float t = SoulMateTheme.easeOutCubic((System.nanoTime() - openStartNanos) / (float) 170_000_000L);
		int dy = Math.round((1.0f - t) * 8.0f);

		graphics.fill(0, 0, this.width, this.height, SoulMateTheme.withAlpha(SoulMateTheme.BG_BACKDROP, t));
		graphics.pose().pushMatrix();
		if (dy != 0) {
			graphics.pose().translate(0.0f, dy);
		}
		SoulMateTheme.drawFramedPanel(graphics, panelX, panelY, panelW, panelH,
				SoulMateTheme.withAlpha(SoulMateTheme.PANEL_BG, t), SoulMateTheme.GOLD_DARK, true);
		graphics.centeredText(this.font, this.title, panelX + panelW / 2, panelY + 10, SoulMateTheme.GOLD_BRIGHT);

		// Left live draft skin preview pedestal
		SoulMateTheme.drawPedestalBackdrop(graphics, previewX, previewY, previewW, previewH);
		CompanionClientResolver.draw2DSkinDoll(
				graphics, currentDraftSkinRef(), previewX + previewW / 2, previewY + previewH - 22, 3);
		String previewName = draftName.isBlank() ? "..." : this.font.plainSubstrByWidth(draftName, previewW - 10);
		graphics.centeredText(this.font, previewName, previewX + previewW / 2, previewY + previewH - 14, SoulMateTheme.GOLD_BRIGHT);

		if (!statusMessage.isEmpty()) {
			graphics.centeredText(this.font, statusMessage, panelX + panelW / 2, panelY + panelH - 12, statusColor);
		}
		super.extractRenderState(graphics, mouseX, mouseY - dy, partialTick);
		graphics.pose().popMatrix();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
