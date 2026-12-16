package com.soulmate.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.soulmate.SoulMateMod;
import com.soulmate.client.anim.CompanionAnimationClipLoader;
import com.soulmate.client.api.SoulMateClientAddon;
import com.soulmate.client.api.SoulMateClientRegistries;
import com.soulmate.client.audio.CustomVoiceAudioPlayer;
import com.soulmate.client.interaction.TactileInteractionClientController;
import com.soulmate.core.anim.AnimationClip;
import com.soulmate.core.anim.CompanionAnimState;
import com.soulmate.core.anim.CompanionAnimationClipRegistry;
import com.soulmate.client.compat.gender.WildfireGenderBridge;
import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.client.render.CompanionEntityRenderer;
import com.soulmate.client.render.CompanionVisualLayerRegistry;
import com.soulmate.client.render.layers.BuiltinFemaleChestLayer;
import com.soulmate.client.render.layers.FemaleGenderCompatLayer;
import com.soulmate.client.screen.CompanionEquipmentScreen;
import com.soulmate.client.screen.CompanionRadialOrdersScreen;
import com.soulmate.client.screen.CompanionSkillTreeScreen;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.client.ui.CompanionHudOverlay;
import com.soulmate.client.ui.CompanionHudWidgetRegistry;
import com.soulmate.client.ui.CompanionRadialActionRegistry;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.client.ui.CompanionUiTabRegistry;
import com.soulmate.client.ui.SoulMateClientUiBootstrap;
import com.soulmate.compat.gender.WildfireGenderCompat;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.menu.SoulMateMenus;
import com.soulmate.network.CompanionUiSnapshot;
import com.soulmate.network.RequestMenuOpenC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;

public final class SoulMateClientMod implements ClientModInitializer {
	private static final KeyMapping.Category KEY_CATEGORY = KeyMapping.Category.register(SoulMateMod.id("controls"));
	private static KeyMapping openMenuKey;
	private static KeyMapping radialOrdersKey;
	private static KeyMapping toggleHudKey;
	private static KeyMapping skillTreeKey;

	public static KeyMapping radialOrdersKey() {
		return radialOrdersKey;
	}

	@Override
	public void onInitializeClient() {
		WildfireGenderBridge.initialize();
		CompanionAnimationClipRegistry.registerDefaults();
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
				CompanionAnimationClipLoader.RELOADER_ID, new CompanionAnimationClipLoader());
		SoulMateClientUiBootstrap.registerDefaults();
		registerVisualLayers();
		loadClientAddons();
		EntityRendererRegistry.register(SoulMateEntities.COMPANION, CompanionEntityRenderer::new);
		MenuScreens.register(SoulMateMenus.COMPANION_EQUIPMENT, CompanionEquipmentScreen::new);
		SoulMateClientNetworking.registerClient();

		openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.soulmate.open_menu", InputConstants.KEY_K, KEY_CATEGORY));
		radialOrdersKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.soulmate.radial_orders", InputConstants.KEY_G, KEY_CATEGORY));
		toggleHudKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.soulmate.toggle_hud", InputConstants.KEY_H, KEY_CATEGORY));
		skillTreeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.soulmate.skill_tree", InputConstants.KEY_J, KEY_CATEGORY));

		HudElementRegistry.addLast(SoulMateMod.id("companion_hud"),
				(graphics, tickCounter) -> CompanionHudOverlay.render(graphics));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			CustomVoiceAudioPlayer.onClientTick(client);
			TactileInteractionClientController.tick(client);
			handleClientKeybinds(client);
		});

		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> CompanionAnimState.remove(entity.getId()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CompanionAnimState.clearAll());

		if (WildfireGenderCompat.isBridgeActive()) {
			ClientTickEvents.END_CLIENT_TICK.register(WildfireGenderBridge::onClientTick);
			ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> WildfireGenderBridge.onEntityUnload(entity));
			ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WildfireGenderBridge.onClientDisconnect());
		}

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			WildfireGenderBridge.onClientDisconnect();
			CompanionAnimState.clearAll();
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

	private static void handleClientKeybinds(Minecraft client) {
		if (client.player == null) {
			return;
		}
		while (openMenuKey.consumeClick()) {
			if (client.gui.screen() == null && ClientPlayNetworking.canSend(RequestMenuOpenC2SPayload.TYPE)) {
				ClientPlayNetworking.send(new RequestMenuOpenC2SPayload(SoulMateNetworking.PROTOCOL_VERSION));
			}
		}
		while (toggleHudKey.consumeClick()) {
			CompanionHudOverlay.toggle();
		}
		while (radialOrdersKey.consumeClick()) {
			if (client.gui.screen() == null) {
				CompanionUiSnapshot snap = SoulMateClientNetworking.latestSnapshot();
				if (snap != null) {
					client.gui.setScreen(new CompanionRadialOrdersScreen(snap));
				}
			}
		}
		while (skillTreeKey.consumeClick()) {
			if (client.gui.screen() == null) {
				CompanionUiSnapshot snap = SoulMateClientNetworking.latestSnapshot();
				if (snap != null) {
					client.gui.setScreen(new CompanionSkillTreeScreen(snap, null));
				}
			}
		}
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

	private static void loadClientAddons() {
		SoulMateClientRegistries clientRegistries = new SoulMateClientRegistries() {
			@Override public void registerUiTab(CompanionUiTab tab) { CompanionUiTabRegistry.register(tab); }
			@Override public void registerHudWidget(CompanionHudWidgetRegistry.HudWidget widget) { CompanionHudWidgetRegistry.register(widget); }
			@Override public void registerRadialAction(CompanionRadialActionRegistry.RadialAction action) { CompanionRadialActionRegistry.register(action); }
			@Override public void registerVisualLayer(Identifier id, CompanionVisualLayerRegistry.LayerFactory factory) { CompanionVisualLayerRegistry.register(id, factory); }
			@Override public void registerAnimationClip(AnimationClip clip) { CompanionAnimationClipRegistry.register(clip); }
		};
		var addons = FabricLoader.getInstance()
				.getEntrypoints(SoulMateClientAddon.ENTRYPOINT_KEY, SoulMateClientAddon.class);
		for (int i = 0; i < addons.size(); i++) {
			addons.get(i).registerClient(clientRegistries);
		}
	}
}
