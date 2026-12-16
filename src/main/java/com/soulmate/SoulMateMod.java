package com.soulmate;

import com.soulmate.api.SoulMateAddon;
import com.soulmate.api.SoulMateApi;
import com.soulmate.api.skill.SkillXpSource;
import com.soulmate.command.CompanionCommands;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.audio.SoulMateSounds;
import com.soulmate.core.dialogue.AiSecretResolver;
import com.soulmate.core.dialogue.DialogueService;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.interaction.InteractionDirector;
import com.soulmate.core.menu.SoulMateMenus;
import com.soulmate.core.pathing.GlobalPathingBudget;
import com.soulmate.core.progression.LifeBranchDatapackLoader;
import com.soulmate.core.progression.ProgressionAndHomeService;
import com.soulmate.core.reaction.ContextualReactionService;
import com.soulmate.core.reaction.ReactionDatapackLoader;
import com.soulmate.core.skill.SkillDatapackLoader;
import com.soulmate.core.skill.SkillEventBus;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.core.util.ServerTaskScheduler;
import com.soulmate.core.world.DeathLootProtectionTracker;
import com.soulmate.network.PacketRateLimiter;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.entity.monster.Enemy;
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
		AiSecretResolver.setSecretFileSupplier(() -> FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".secret"));
		SoulMateSounds.register();
		SoulMateEntities.register();
		SoulMateMenus.register();
		SoulMateNetworking.registerCommon();
		loadAddons();
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(
				SkillDatapackLoader.RELOADER_ID, new SkillDatapackLoader());
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(
				LifeBranchDatapackLoader.RELOADER_ID, new LifeBranchDatapackLoader());
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(
				ReactionDatapackLoader.RELOADER_ID, new ReactionDatapackLoader());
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
		SoulMateApi.bindRegistriesView(registries.asReadOnlyView());
	}

	private static void registerServerHooks() {
		ServerTickEvents.START_SERVER_TICK.register(server ->
				GlobalPathingBudget.beginServerTick(SoulMateConfig.current().globalAstarTimeBudgetNanos()));
		ServerTickEvents.END_SERVER_TICK.register(ServerTaskScheduler::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ServerTaskScheduler.clear();
			ServerSkinStorage.shutdown();
			DialogueService.shutdown();
			PacketRateLimiter.clearAll();
			GlobalPathingBudget.reset();
			DeathLootProtectionTracker.clearAll();
			InteractionDirector.clearAll();
		});

		// Stage 17: Intercept empty-hand LMB on owner's companion so tactile petting never deals damage
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (entity instanceof CompanionEntity companion
					&& companion.isOwnedBy(player)
					&& SoulMateConfig.current().interactionsAndAnim().tactileLmbInteractionsEnabled()) {
				boolean emptyRequired = SoulMateConfig.current().interactionsAndAnim().tactileRequireEmptyHand();
				if (!emptyRequired || player.getMainHandItem().isEmpty()) {
					return net.minecraft.world.InteractionResult.FAIL;
				}
			}
			return net.minecraft.world.InteractionResult.PASS;
		});

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
			if (entity instanceof ServerPlayer victim) {
				DeathLootProtectionTracker.onPlayerDeath(victim);
				if (victim.level() instanceof net.minecraft.server.level.ServerLevel sl) {
					ContextualReactionService.onOwnerDied(sl, victim);
				}
			} else if (entity instanceof Enemy && damageSource.getEntity() instanceof ServerPlayer killer) {
				SkillEventBus.onOwnerCoopAction(killer, SkillXpSource.OWNER_COOP_KILL);
				if (entity.level() instanceof net.minecraft.server.level.ServerLevel sl) {
					ProgressionAndHomeService.onOwnerKilledHostile(sl, killer, entity.blockPosition());
					boolean isBoss = entity.getMaxHealth() >= 100.0f;
					ContextualReactionService.onOwnerKilledMob(sl, killer, isBoss);
				}
			} else if (entity instanceof net.minecraft.world.entity.animal.Animal && damageSource.getEntity() instanceof ServerPlayer hunter) {
				if (entity.level() instanceof net.minecraft.server.level.ServerLevel sl) {
					ProgressionAndHomeService.onOwnerKilledPassive(sl, hunter, entity.blockPosition());
				}
			}
		});

		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer serverPlayer) {
				SkillEventBus.onOwnerCoopAction(serverPlayer, SkillXpSource.OWNER_COOP_MINE);
				if (world instanceof net.minecraft.server.level.ServerLevel sl) {
					ProgressionAndHomeService.onOwnerBrokeBlock(sl, serverPlayer, pos, state);
					ContextualReactionService.onOwnerBrokeBlock(sl, serverPlayer, pos, state);
				}
			}
		});

		EntitySleepEvents.STOP_SLEEPING.register((entity, sleepingPos) -> {
			if (entity instanceof ServerPlayer serverPlayer
					&& serverPlayer.level() instanceof net.minecraft.server.level.ServerLevel sl
					&& sleepingPos != null) {
				ProgressionAndHomeService.onOwnerSleptAt(sl, serverPlayer, sleepingPos);
				ContextualReactionService.onOwnerSlept(sl, serverPlayer);
			}
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID uuid = handler.getPlayer().getUUID();
			PacketRateLimiter.clearPlayer(uuid);
			DialogueService.clearPlayer(uuid);
		});

		// Stage 8: Intercept @<CompanionName> messages in server chat
		ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
			if (sender == null || message == null) {
				return true;
			}
			String raw = message.signedContent();
			if (raw == null || !raw.trim().startsWith("@")) {
				return true;
			}
			var server = sender.level().getServer();
			if (server == null) {
				return true;
			}
			CompanionEntity companion = WorldCompanionManager.get(server).resolveExistingCompanion(sender);
			if (companion == null) {
				return true;
			}
			String directed = DialogueService.extractMentionedMessage(raw, companion.profile().name());
			if (directed == null) {
				return true;
			}
			sender.sendSystemMessage(net.minecraft.network.chat.Component.literal("[" + sender.getName().getString() + " -> " + companion.profile().name() + "] " + directed)
					.withStyle(net.minecraft.ChatFormatting.GRAY));
			DialogueService.submitPlayerMessage(sender, companion, directed);
			return false;
		});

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
