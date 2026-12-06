package com.soulmate.client;

import com.soulmate.SoulMateMod;
import com.soulmate.client.audio.CustomVoiceAudioPlayer;
import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.client.render.CompanionEntityRenderer;
import com.soulmate.client.render.CompanionVisualLayerRegistry;
import com.soulmate.client.render.layers.BuiltinFemaleChestLayer;
import com.soulmate.client.render.layers.FemaleGenderCompatLayer;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.compat.gender.WildfireGenderCompat;
import com.soulmate.core.entity.SoulMateEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class SoulMateClientMod implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		registerVisualLayers();
		EntityRendererRegistry.register(SoulMateEntities.COMPANION, CompanionEntityRenderer::new);
		SoulMateClientNetworking.registerClient();

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			AsyncSkinManager.shutdown();
			CustomVoiceAudioPlayer.shutdown();
		});

		SoulMateMod.LOGGER.info(
				"SoulMate ({}) client initialized ({} visual layers, wildfireCompat={}).",
				SoulMateMod.MOD_ID,
				CompanionVisualLayerRegistry.all().size(),
				WildfireGenderCompat.isLoaded());
	}

	private static void registerVisualLayers() {
		CompanionVisualLayerRegistry.register(
				SoulMateMod.id("builtin_female_chest"),
				(parent, ctx) -> new BuiltinFemaleChestLayer(parent));

		if (WildfireGenderCompat.isLoaded()) {
			CompanionVisualLayerRegistry.register(
					SoulMateMod.id("wildfire_gender_compat"),
					(parent, ctx) -> new FemaleGenderCompatLayer(parent));
		}
	}
}
