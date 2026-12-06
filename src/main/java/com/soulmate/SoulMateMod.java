package com.soulmate;

import com.soulmate.api.SoulMateAddon;
import com.soulmate.command.CompanionCommands;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.core.util.ServerTaskScheduler;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.UUID;

public final class SoulMateMod implements ModInitializer {
	public static final String MOD_ID = "soulmate";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		SoulMateEntities.register();
		loadAddons();
		registerServerHooks();
		LOGGER.info("SoulMate ({}) common entrypoint initialized on Minecraft 26.3 ({} BT branches, {} sensors).",
				MOD_ID,
				SoulMateRegistriesImpl.instance().behaviorBranches().size(),
				SoulMateRegistriesImpl.instance().sensors().size());
	}

	private static void loadAddons() {
		List<SoulMateAddon> addons = FabricLoader.getInstance()
				.getEntrypoints(SoulMateAddon.ENTRYPOINT_KEY, SoulMateAddon.class);
		SoulMateRegistriesImpl registries = SoulMateRegistriesImpl.instance();
		for (int i = 0; i < addons.size(); i++) {
			SoulMateAddon addon = addons.get(i);
			addon.register(registries);
		}
	}

	private static void registerServerHooks() {
		ServerTickEvents.END_SERVER_TICK.register(ServerTaskScheduler::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ServerTaskScheduler.clear());

		// Fabric JOIN fires before the player is fully added to the server player list on 26.3:
		// defer companion lookup/spawn by 10 ticks via ServerTaskScheduler.
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			UUID playerUuid = handler.getPlayer().getUUID();
			ServerTaskScheduler.schedule(WorldCompanionManager.JOIN_SPAWN_DELAY_TICKS, srv -> {
				ServerPlayer player = srv.getPlayerList().getPlayer(playerUuid);
				if (player != null && !player.isRemoved()) {
					WorldCompanionManager.get(srv).ensureCompanionForPlayer(player);
				}
			});
		});

		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) ->
				WorldCompanionManager.get(destination.getServer()).onPlayerChangedDimension(player));

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				CompanionCommands.register(dispatcher));
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
