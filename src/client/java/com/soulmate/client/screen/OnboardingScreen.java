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
	private Button dismissButton;
	private boolean confirmDismissArmed = false;
	private long confirmDismissExpiresAtMs = 0L;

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
		int panelW = 240;
		int left = (this.width - panelW) / 2;
		int y = Math.max(36, (this.height - 210) / 2);

		this.nameBox = new EditBox(this.font, left, y, panelW, 20, Component.translatable("screen.soulmate.onboarding.name"));
		this.nameBox.setMaxLength(ProfileComponent.MAX_NAME_LENGTH);
		this.nameBox.setValue(draftName);
		this.nameBox.setResponder(val -> this.draftName = val);
		addRenderableWidget(this.nameBox);
		y += 26;

		boolean genderCompatActive = WildfireGenderCompat.isBridgeActive();
		int genderBtnW = genderCompatActive ? 156 : panelW;
		this.genderButton = addRenderableWidget(Button.builder(genderLabel(), btn -> cycleGender())
				.bounds(left, y, genderBtnW, 20)
				.build());
		if (genderCompatActive) {
			this.genderCompatButton = addRenderableWidget(Button.builder(
							Component.translatable("screen.soulmate.onboarding.gender_compat"),
							btn -> this.minecraft.gui.setScreen(new FemaleGenderCompatScreen(this)))
					.bounds(left + 160, y, 80, 20)
					.build());
			this.genderCompatButton.active = genders.get(genderIndex).femaleModel();
		} else {
			this.genderCompatButton = null;
		}
		y += 24;

		this.voiceButton = addRenderableWidget(Button.builder(voiceLabel(), btn -> cycleVoice())
				.bounds(left, y, 138, 20)
				.build());
		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.onboarding.voice_test"), btn -> testVoice())
				.bounds(left + 142, y, 42, 20)
				.build());
		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.onboarding.voice_reload"), btn -> reloadCustomVoices())
				.bounds(left + 188, y, 52, 20)
				.build());
		y += 24;

		this.skinSourceButton = addRenderableWidget(Button.builder(skinSourceLabel(), btn -> cycleSkinSource())
				.bounds(left, y, 146, 20)
				.build());
		this.skinModelButton = addRenderableWidget(Button.builder(skinModelLabel(), btn -> toggleSkinModel())
				.bounds(left + 150, y, 90, 20)
				.build());
		y += 24;

		this.presetButton = addRenderableWidget(Button.builder(presetLabel(), btn -> cyclePreset())
				.bounds(left, y, panelW, 20)
				.build());
		this.skinInputBox = new EditBox(this.font, left, y, panelW, 20, Component.translatable("screen.soulmate.onboarding.skin_input"));
		this.skinInputBox.setMaxLength(260);
		this.skinInputBox.setValue(draftSkinInput);
		this.skinInputBox.setResponder(val -> this.draftSkinInput = val);
		addRenderableWidget(this.skinInputBox);
		updateSkinInputVisibility();
		y += 30;

		addRenderableWidget(Button.builder(Component.translatable("screen.soulmate.onboarding.save"), btn -> saveAndClose())
				.bounds(left, y, 152, 22)
				.build());
		if (initialProfile.configured()) {
			// Editing an existing companion (/companion customize): show safe Cancel instead of 1-click Dismiss
			this.dismissButton = addRenderableWidget(Button.builder(
							Component.translatable("screen.soulmate.onboarding.cancel"), btn -> this.onClose())
					.bounds(left + 156, y, 84, 22)
					.build());
		} else {
			this.dismissButton = addRenderableWidget(Button.builder(
							Component.translatable("screen.soulmate.onboarding.dismiss"), btn -> dismissAndClose())
					.bounds(left + 156, y, 84, 22)
					.build());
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
		return Component.translatable("screen.soulmate.onboarding.gender", genders.get(genderIndex).displayName());
	}

	private Component voiceLabel() {
		return Component.translatable("screen.soulmate.onboarding.voice", voicePacks.get(voiceIndex).displayName());
	}

	private Component skinSourceLabel() {
		return Component.translatable("screen.soulmate.onboarding.skin_source", skinSources.get(skinSourceIndex).displayName());
	}

	private Component skinModelLabel() {
		return Component.translatable("screen.soulmate.onboarding.skin_model", skinModelType.key());
	}

	private Component presetLabel() {
		return Component.translatable("screen.soulmate.onboarding.skin_preset", AsyncSkinManager.PRESET_NAMES.get(presetIndex));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		int topY = Math.max(16, (this.height - 210) / 2 - 20);
		graphics.centeredText(this.font, this.title, this.width / 2, topY, 0xFFFFFFFF);
		if (!statusMessage.isEmpty()) {
			graphics.centeredText(this.font, statusMessage, this.width / 2, topY + 178, statusColor);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
