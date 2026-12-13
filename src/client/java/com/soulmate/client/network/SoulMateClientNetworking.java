package com.soulmate.client.network;

import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.client.audio.CustomVoiceAudioPlayer;
import com.soulmate.client.screen.CompanionMenuScreen;
import com.soulmate.client.screen.OnboardingScreen;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.network.CompanionUiSnapshot;
import com.soulmate.network.CompanionUiSyncS2CPayload;
import com.soulmate.network.OpenCompanionMenuS2CPayload;
import com.soulmate.network.OpenOnboardingS2CPayload;
import com.soulmate.network.PlayCompanionVoiceS2CPayload;
import com.soulmate.network.ProfileSyncS2CPayload;
import com.soulmate.network.SkinDataS2CPayload;
import com.soulmate.network.SkinRequestStatusS2CPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class SoulMateClientNetworking {
	private static final Map<Integer, ProfileComponent> SYNCED_PROFILES = new ConcurrentHashMap<>();
	private static volatile CompanionUiSnapshot latestSnapshot = null;

	private SoulMateClientNetworking() {
	}

	public static CompanionUiSnapshot latestSnapshot() {
		return latestSnapshot;
	}

	public static ProfileComponent resolveClientProfile(CompanionEntity entity) {
		ProfileComponent cached = SYNCED_PROFILES.get(entity.getId());
		return cached != null ? cached : entity.profile();
	}

	public static void registerClient() {
		ClientPlayNetworking.registerGlobalReceiver(OpenOnboardingS2CPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != SoulMateNetworking.PROTOCOL_VERSION) {
				return;
			}
			SYNCED_PROFILES.put(payload.companionEntityId(), payload.currentProfile());
			context.client().execute(() ->
					context.client().gui.setScreen(new OnboardingScreen(payload.currentProfile())));
		});

		ClientPlayNetworking.registerGlobalReceiver(CompanionUiSyncS2CPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != SoulMateNetworking.PROTOCOL_VERSION) {
				return;
			}
			CompanionUiSnapshot snap = payload.snapshot();
			latestSnapshot = snap;
			SYNCED_PROFILES.put(snap.entityId(), snap.profile());
			context.client().execute(() -> {
				if (payload.openScreen()) {
					context.client().gui.setScreen(new CompanionMenuScreen(snap));
				} else if (context.client().gui.screen() instanceof CompanionMenuScreen menu) {
					menu.applyLiveSnapshot(snap);
				}
			});
		});

		ClientPlayNetworking.registerGlobalReceiver(OpenCompanionMenuS2CPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != SoulMateNetworking.PROTOCOL_VERSION) {
				return;
			}
			SYNCED_PROFILES.put(payload.companionEntityId(), payload.profile());
			context.client().execute(() -> context.client().gui.setScreen(new CompanionMenuScreen(
					payload.profile(),
					payload.activeTaskSummary(),
					payload.inventoryItemCount(),
					CompanionStance.fromName(payload.stanceName()),
					payload.foodLevel())));
		});

		ClientPlayNetworking.registerGlobalReceiver(ProfileSyncS2CPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != SoulMateNetworking.PROTOCOL_VERSION) {
				return;
			}
			SYNCED_PROFILES.put(payload.companionEntityId(), payload.profile());
			context.client().execute(() -> {
				if (context.client().level == null) {
					return;
				}
				Entity entity = context.client().level.getEntity(payload.companionEntityId());
				if (entity instanceof CompanionEntity companion) {
					companion.applyProfile(payload.profile());
				}
				SoulMateMod.LOGGER.debug("Synced companion profile on client: entityId={}, name='{}'",
						payload.companionEntityId(), payload.profile().name());
			});
		});

		ClientPlayNetworking.registerGlobalReceiver(SkinDataS2CPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != SoulMateNetworking.PROTOCOL_VERSION) {
				SoulMateMod.LOGGER.warn("Protocol mismatch on SkinDataS2C (server={}, client={})",
						payload.protocolVersion(), SoulMateNetworking.PROTOCOL_VERSION);
				return;
			}
			AsyncSkinManager.onSkinDataReceived(payload.sha256Hex(), payload.pngBytes());
		});

		ClientPlayNetworking.registerGlobalReceiver(SkinRequestStatusS2CPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != SoulMateNetworking.PROTOCOL_VERSION) {
				return;
			}
			AsyncSkinManager.onSkinRequestStatus(payload.sha256Hex(), payload.status());
		});

		ClientPlayNetworking.registerGlobalReceiver(PlayCompanionVoiceS2CPayload.TYPE, (payload, context) -> {
			if (payload.protocolVersion() != SoulMateNetworking.PROTOCOL_VERSION) {
				return;
			}
			context.client().execute(() -> CustomVoiceAudioPlayer.playInWorld(
					payload.companionEntityId(),
					payload.voicePackId(),
					payload.voiceEvent(),
					payload.fallbackSoundId()));
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			SYNCED_PROFILES.clear();
			latestSnapshot = null;
			AsyncSkinManager.clearSessionCache();
			CustomVoiceAudioPlayer.stopAll();
		});
	}
}
