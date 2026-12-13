package com.soulmate;

import com.soulmate.api.SoulMateAddon;
import com.soulmate.command.CompanionCommands;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.audio.SoulMateSounds;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.menu.SoulMateMenus;
import com.soulmate.core.pathing.GlobalPathingBudget;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.core.util.ServerTaskScheduler;
import com.soulmate.core.world.DeathLootProtectionTracker;
import com.soulmate.network.PacketRateLimiter;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

public final class SoulMateMod implements ModInitializer {
	public static final String MOD_ID = "soulmate";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		SoulMateConfig.loadOrCreate(configFilePath());
		SoulMateSounds.register();
		SoulMateEntities.register();
		SoulMateMenus.register();
		SoulMateNetworking.registerCommon();
		loadAddons();
		CustomVoicePackLoader.scanAndRegister(customVoicesDir(), SoulMateRegistriesImpl.instance().voicePacks());
		registerServerHooks();

		SoulMateRegistriesImpl reg = SoulMateRegistriesImpl.instance();
		LOGGER.info(
				"SoulMate ({}) common initialized on MC 26.3 ({} branches, {} sensors, {} tasks, {} genders, {} voice packs, {} skin sources).",
				MOD_ID,
				reg.behaviorBranches().size(),
				reg.sensors().size(),
				reg.tasks().size(),
				reg.genderProfiles().size(),
				reg.voicePacks().size(),
				reg.skinSources().size());
	}

	private static void loadAddons() {
		List<SoulMateAddon> addons = FabricLoader.getInstance()
				.getEntrypoints(SoulMateAddon.ENTRYPOINT_KEY, SoulMateAddon.class);
		SoulMateRegistriesImpl registries = SoulMateRegistriesImpl.instance();
		for (int i = 0; i < addons.size(); i++) {
			addons.get(i).register(registries);
		}
		registries.freeze();
	}

	private static void registerServerHooks() {
		ServerTickEvents.START_SERVER_TICK.register(server ->
				GlobalPathingBudget.beginServerTick(SoulMateConfig.current().globalAstarTimeBudgetNanos()));
		ServerTickEvents.END_SERVER_TICK.register(ServerTaskScheduler::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ServerTaskScheduler.clear();
			ServerSkinStorage.shutdown();
			PacketRateLimiter.clearAll();
			GlobalPathingBudget.reset();
			DeathLootProtectionTracker.clearAll();
		});

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
			if (entity instanceof ServerPlayer victim) {
				DeathLootProtectionTracker.onPlayerDeath(victim);
			}
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				PacketRateLimiter.clearPlayer(handler.getPlayer().getUUID()));

		// Fabric JOIN fires before the player is fully added to the server player list on 26.3:
		// defer companion lookup/spawn and Onboarding UI by 10 ticks via ServerTaskScheduler.
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			UUID playerUuid = handler.getPlayer().getUUID();
			ServerTaskScheduler.schedule(WorldCompanionManager.JOIN_SPAWN_DELAY_TICKS, srv -> {
				ServerPlayer player = srv.getPlayerList().getPlayer(playerUuid);
				if (player != null && !player.isRemoved()) {
					WorldCompanionManager.get(srv).onPlayerJoinDelayed(player);
				}
			});
		});

		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) ->
				WorldCompanionManager.get(destination.getServer()).onPlayerChangedDimension(player));

		ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
			if (entity instanceof CompanionEntity companion && !companion.isDeadOrDying()) {
				WorldCompanionManager.get(world.getServer()).onCompanionUnloaded(companion, world);
			}
		});

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				CompanionCommands.register(dispatcher));
	}

	public static Path configFilePath() {
		return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json");
	}

	public static Path customVoicesDir() {
		return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID).resolve("voices");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
