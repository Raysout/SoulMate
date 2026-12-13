package com.soulmate.client;

import com.soulmate.SoulMateMod;
import com.soulmate.client.audio.CustomVoiceAudioPlayer;
import com.soulmate.client.compat.gender.WildfireGenderBridge;
import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.client.render.CompanionEntityRenderer;
import com.soulmate.client.render.CompanionVisualLayerRegistry;
import com.soulmate.client.render.layers.BuiltinFemaleChestLayer;
import com.soulmate.client.render.layers.FemaleGenderCompatLayer;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.compat.gender.WildfireGenderCompat;
import com.soulmate.core.entity.SoulMateEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class SoulMateClientMod implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		WildfireGenderBridge.initialize();
		registerVisualLayers();
		EntityRendererRegistry.register(SoulMateEntities.COMPANION, CompanionEntityRenderer::new);
		SoulMateClientNetworking.registerClient();
		ClientTickEvents.END_CLIENT_TICK.register(CustomVoiceAudioPlayer::onClientTick);

		if (WildfireGenderCompat.isBridgeActive()) {
			ClientTickEvents.END_CLIENT_TICK.register(WildfireGenderBridge::onClientTick);
			ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> WildfireGenderBridge.onEntityUnload(entity));
			ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WildfireGenderBridge.onClientDisconnect());
		}

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			WildfireGenderBridge.onClientDisconnect();
			AsyncSkinManager.shutdown();
			CustomVoiceAudioPlayer.shutdown();
		});

		SoulMateMod.LOGGER.info(
				"SoulMate ({}) client initialized ({} visual layers, femaleGenderMod={}, bridgeActive={}).",
				SoulMateMod.MOD_ID,
				CompanionVisualLayerRegistry.all().size(),
				WildfireGenderCompat.isLoaded(),
				WildfireGenderCompat.isBridgeActive());
	}

	private static void registerVisualLayers() {
		CompanionVisualLayerRegistry.register(
				SoulMateMod.id("builtin_female_chest"),
				(parent, ctx) -> new BuiltinFemaleChestLayer(parent));

		if (WildfireGenderCompat.isBridgeActive()) {
			CompanionVisualLayerRegistry.register(
					SoulMateMod.id("wildfire_gender_compat"),
					(parent, ctx) -> new FemaleGenderCompatLayer(parent, ctx.getEquipmentRenderer()));
		}
	}
}
