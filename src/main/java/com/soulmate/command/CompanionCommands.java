package com.soulmate.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.dialogue.DialogueService;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.state.CompanionRecord;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class CompanionCommands {
	private static final SuggestionProvider<CommandSourceStack> TASK_SUGGESTIONS = (ctx, builder) -> {
		List<CompanionTaskDefinition> defs = SoulMateRegistriesImpl.instance().tasks().all();
		List<String> ids = new java.util.ArrayList<>(defs.size());
		for (int i = 0; i < defs.size(); i++) {
			Identifier id = defs.get(i).id();
			ids.add(SoulMateMod.MOD_ID.equals(id.getNamespace()) ? id.getPath() : id.toString());
		}
		return SharedSuggestionProvider.suggest(ids, builder);
	};

	private static final SuggestionProvider<CommandSourceStack> REQUEST_SUGGESTIONS = (ctx, builder) -> {
		List<CompanionRequestHandler> handlers = SoulMateRegistriesImpl.instance().requests().all();
		List<String> ids = new java.util.ArrayList<>(handlers.size());
		for (int i = 0; i < handlers.size(); i++) {
			Identifier id = handlers.get(i).id();
			ids.add(SoulMateMod.MOD_ID.equals(id.getNamespace()) ? id.getPath() : id.toString());
		}
		return SharedSuggestionProvider.suggest(ids, builder);
	};

	private CompanionCommands() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("companion")
				.then(Commands.literal("debug").executes(CompanionCommands::runDebug))
				.then(Commands.literal("recall").executes(CompanionCommands::runRecall))
				.then(Commands.literal("dismiss").executes(CompanionCommands::runDismiss))
				.then(Commands.literal("summon").executes(CompanionCommands::runSummon))
				.then(Commands.literal("customize").executes(CompanionCommands::runCustomize))
				.then(Commands.literal("menu").executes(CompanionCommands::runMenu))
				.then(Commands.literal("inventory").executes(CompanionCommands::runInventory))
				.then(Commands.literal("pathdebug")
						.requires(CompanionCommands::hasAdminOrSingleplayerAccess)
						.executes(CompanionCommands::runPathDebug))
				.then(Commands.literal("cancel").executes(CompanionCommands::runCancel))
				.then(Commands.literal("config")
						.requires(CompanionCommands::hasAdminOrSingleplayerAccess)
						.then(Commands.literal("reload").executes(CompanionCommands::runConfigReload)))
				.then(Commands.literal("anim")
						.requires(CompanionCommands::hasAdminOrSingleplayerAccess)
						.then(Commands.literal("preview").executes(CompanionCommands::runAnimPreview))
						.then(Commands.literal("play")
								.then(Commands.argument("clipId", IdentifierArgument.id())
										.executes(ctx -> runAnimPlay(ctx, IdentifierArgument.getId(ctx, "clipId"))))))
				.then(Commands.literal("ai").executes(CompanionCommands::runAiStatus))
				.then(Commands.literal("say")
						.then(Commands.argument("message", StringArgumentType.greedyString())
								.executes(ctx -> runSay(ctx, StringArgumentType.getString(ctx, "message")))))
				.then(Commands.literal("voices")
						.requires(CompanionCommands::hasAdminOrSingleplayerAccess)
						.executes(CompanionCommands::runVoices))
				.then(Commands.literal("stance")
						.then(Commands.literal("follow").executes(ctx -> runStance(ctx, CompanionStance.FOLLOW)))
						.then(Commands.literal("stay").executes(ctx -> runStance(ctx, CompanionStance.STAY)))
						.then(Commands.literal("assist").executes(ctx -> runStance(ctx, CompanionStance.ASSIST))))
				.then(Commands.literal("waypoint")
						.then(Commands.literal("list").executes(CompanionCommands::runWaypointList))
						.then(Commands.literal("set")
								.then(Commands.argument("name", StringArgumentType.word())
										.executes(ctx -> runWaypointSet(ctx, StringArgumentType.getString(ctx, "name")))))
						.then(Commands.literal("remove")
								.then(Commands.argument("name", StringArgumentType.word())
										.executes(ctx -> runWaypointRemove(ctx, StringArgumentType.getString(ctx, "name")))))
						.then(Commands.literal("goto")
								.then(Commands.argument("name", StringArgumentType.word())
										.executes(ctx -> runWaypointGoto(ctx, StringArgumentType.getString(ctx, "name"))))))
				.then(Commands.literal("ask")
						.then(Commands.argument("requestId", IdentifierArgument.id())
								.suggests(REQUEST_SUGGESTIONS)
								.executes(ctx -> runAsk(ctx, null))
								.then(Commands.argument("args", StringArgumentType.greedyString())
										.executes(ctx -> runAsk(ctx, StringArgumentType.getString(ctx, "args"))))))
				.then(Commands.literal("task")
						.then(Commands.argument("taskId", IdentifierArgument.id())
								.suggests(TASK_SUGGESTIONS)
								.executes(ctx -> runTask(ctx, null, null))
								.then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
										.executes(ctx -> runTask(ctx, IntegerArgumentType.getInteger(ctx, "count"), null))
										.then(Commands.argument("target", StringArgumentType.greedyString())
												.executes(ctx -> runTask(
														ctx,
														IntegerArgumentType.getInteger(ctx, "count"),
														StringArgumentType.getString(ctx, "target"))))))));

		// Stage 8: Quick chat shortcut /sm <message>
		dispatcher.register(Commands.literal("sm")
				.then(Commands.argument("message", StringArgumentType.greedyString())
						.executes(ctx -> runSay(ctx, StringArgumentType.getString(ctx, "message")))));
	}

	private static int runDebug(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.player_only"));
			return 0;
		}
		WorldCompanionManager manager = WorldCompanionManager.get(player.level().getServer());
		Optional<CompanionRecord> recordOpt = manager.getRecord(player.getUUID());
		if (recordOpt.isEmpty()) {
			ctx.getSource().sendSuccess(() -> Component.translatable("command.soulmate.no_record"), false);
			return 0;
		}

		CompanionRecord record = recordOpt.get();
		Optional<CompanionEntity> loadedOpt = manager.findLoadedCompanion(player.level().getServer(), player.getUUID());
		ProfileComponent profile = record.profile();
		StringBuilder sb = new StringBuilder();
		sb.append("[SoulMate Debug]\n");
		sb.append("  UUID: ").append(record.companionUuid()).append(" (gen ").append(record.generationId()).append(")\n");
		sb.append("  Profile: '").append(profile.name()).append("' | gender=").append(profile.genderId())
				.append(" | voice=").append(profile.voicePackId()).append('\n');
		sb.append("  State: ").append(record.state()).append(" | Loaded: ").append(loadedOpt.isPresent()).append('\n');

		if (loadedOpt.isPresent()) {
			CompanionEntity companion = loadedOpt.get();
			companion.brain().appendDebugLines(sb, companion.level().getGameTime());
		} else {
			sb.append("  LastPos: ").append(record.lastPos().map(Object::toString).orElse("unknown"));
		}

		String message = sb.toString();
		ctx.getSource().sendSuccess(() -> Component.literal(message), false);
		return 1;
	}

	private static boolean hasAdminOrSingleplayerAccess(CommandSourceStack source) {
		var server = source.getServer();
		if (server != null && !server.isDedicatedServer()) {
			return true;
		}
		return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	private static int runRecall(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		WorldCompanionManager manager = WorldCompanionManager.get(player.level().getServer());
		Optional<CompanionRecord> recOpt = manager.getRecord(player.getUUID());
		if (recOpt.isPresent() && recOpt.get().isDismissed()) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.recall_dismissed"));
			return 0;
		}
		CompanionEntity companion = manager.recallCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.respawning"));
			return 0;
		}
		ctx.getSource().sendSuccess(
				() -> Component.translatable("command.soulmate.recalled",
						companion.getUUID().toString(), Integer.toString(companion.generationId())),
				false);
		return 1;
	}

	private static int runDismiss(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		boolean dismissed = WorldCompanionManager.get(player.level().getServer()).dismissCompanion(player);
		ctx.getSource().sendSuccess(
				() -> Component.translatable(dismissed ? "command.soulmate.dismissed" : "command.soulmate.already_dismissed"),
				false);
		return dismissed ? 1 : 0;
	}

	private static int runSummon(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).summonCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.respawning"));
			return 0;
		}
		ctx.getSource().sendSuccess(
				() -> Component.translatable("command.soulmate.summoned", companion.profile().name()),
				false);
		return 1;
	}

	private static int runCustomize(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.no_record"));
			return 0;
		}
		SoulMateNetworking.sendOpenOnboarding(player, companion);
		return 1;
	}

	private static int runMenu(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.no_record"));
			return 0;
		}
		SoulMateNetworking.sendOpenMenu(player, companion);
		return 1;
	}

	private static int runInventory(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.no_record"));
			return 0;
		}
		return companion.openInventoryMenu(player) ? 1 : 0;
	}

	private static int runPathDebug(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.no_record"));
			return 0;
		}
		boolean enabled = companion.navigationService().togglePathDebug();
		ctx.getSource().sendSuccess(
				() -> Component.translatable("command.soulmate.pathdebug", enabled ? "ON" : "OFF"), false);
		return 1;
	}

	private static int runCancel(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		WorldCompanionManager manager = WorldCompanionManager.get(player.level().getServer());
		manager.clearTaskQueue(player.getUUID());
		Optional<CompanionEntity> loaded = manager.findLoadedCompanion(player.level().getServer(), player.getUUID());
		if (loaded.isEmpty()) {
			return 1;
		}
		loaded.get().cancelOrders(player);
		return 1;
	}

	private static int runConfigReload(CommandContext<CommandSourceStack> ctx) {
		SoulMateConfig reloaded = SoulMateConfig.loadOrCreate(SoulMateMod.configFilePath());
		ctx.getSource().sendSuccess(
				() -> Component.translatable("command.soulmate.config_reloaded", reloaded.aiMode()),
				false);
		return 1;
	}

	private static int runStance(CommandContext<CommandSourceStack> ctx, CompanionStance stance) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.no_record"));
			return 0;
		}
		return companion.setStanceFromOwner(player, stance) ? 1 : 0;
	}

	private static int runTask(CommandContext<CommandSourceStack> ctx, Integer count, String target) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		Identifier rawId = IdentifierArgument.getId(ctx, "taskId");
		Identifier taskId = resolveTaskId(rawId);
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.no_record"));
			return 0;
		}
		Map<String, String> params = new HashMap<>();
		if (count != null) {
			params.put("count", Integer.toString(count));
		}
		if (target != null && !target.isBlank()) {
			params.put("target", stripOuterQuotes(target.trim()));
		}
		boolean ok = companion.issueOrder(player, taskId, params);
		if (!ok) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.unknown_task", taskId.toString()));
			return 0;
		}
		return 1;
	}

	private static int runAsk(CommandContext<CommandSourceStack> ctx, String rawArgs) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		Identifier rawId = IdentifierArgument.getId(ctx, "requestId");
		Identifier reqId = resolveRequestId(rawId);
		Optional<CompanionRequestHandler> handlerOpt = SoulMateRegistriesImpl.instance().requests().get(reqId);
		if (handlerOpt.isEmpty()) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.unknown_request", reqId.toString()));
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.no_record"));
			return 0;
		}
		Map<String, String> params = new HashMap<>();
		List<TaskParamSpec> specs = handlerOpt.get().parameters();
		if (rawArgs != null && !rawArgs.isBlank()) {
			String[] parts = rawArgs.trim().split("\\s+", 2);
			if (parts.length > 0 && !specs.isEmpty()) {
				params.put(specs.get(0).name(), stripOuterQuotes(parts[0]));
			}
			if (parts.length > 1 && specs.size() > 1) {
				params.put(specs.get(1).name(), stripOuterQuotes(parts[1]));
			}
		}
		return companion.submitRequest(player, reqId, params).isPresent() ? 1 : 0;
	}

	private static Identifier resolveTaskId(Identifier id) {
		var tasks = SoulMateRegistriesImpl.instance().tasks();
		if (tasks.get(id).isPresent()) {
			return id;
		}
		if ("minecraft".equals(id.getNamespace())) {
			Identifier soulmateId = SoulMateMod.id(id.getPath());
			if (tasks.get(soulmateId).isPresent()) {
				return soulmateId;
			}
		}
		return id;
	}

	private static Identifier resolveRequestId(Identifier id) {
		var requests = SoulMateRegistriesImpl.instance().requests();
		if (requests.get(id).isPresent()) {
			return id;
		}
		if ("minecraft".equals(id.getNamespace())) {
			Identifier soulmateId = SoulMateMod.id(id.getPath());
			if (requests.get(soulmateId).isPresent()) {
				return soulmateId;
			}
		}
		return id;
	}

	private static String stripOuterQuotes(String value) {
		if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
			return value.substring(1, value.length() - 1);
		}
		return value;
	}

	private static int runVoices(CommandContext<CommandSourceStack> ctx) {
		int customCount = CustomVoicePackLoader.scanAndRegister(
				SoulMateMod.customVoicesDir(),
				SoulMateRegistriesImpl.instance().voicePacks());
		List<VoicePack> all = SoulMateRegistriesImpl.instance().voicePacks().all();
		StringBuilder sb = new StringBuilder("[SoulMate Voices] Total=").append(all.size())
				.append(" (custom=").append(customCount).append("):");
		for (int i = 0; i < all.size(); i++) {
			VoicePack pack = all.get(i);
			sb.append("\n  - ").append(pack.id()).append(" [").append(pack.displayName()).append(']');
		}
		String msg = sb.toString();
		ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
		return all.size();
	}

	private static int runWaypointSet(CommandContext<CommandSourceStack> ctx, String name) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(ctx.getSource().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("message.soulmate.command.no_companion"));
			return 0;
		}
		BlockPos3i pos = new BlockPos3i(player.getBlockX(), player.getBlockY(), player.getBlockZ());
		WaypointMemory wm = companion.brain().memoryStore().get(WaypointMemory.TYPE);
		wm.rememberWaypoint(name, pos, player.level().getGameTime());
		companion.syncStateToManagerNow();
		ctx.getSource().sendSuccess(() -> Component.translatable(
				"message.soulmate.waypoint.set", name, pos.x(), pos.y(), pos.z()), false);
		return 1;
	}

	private static int runWaypointRemove(CommandContext<CommandSourceStack> ctx, String name) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(ctx.getSource().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("message.soulmate.command.no_companion"));
			return 0;
		}
		boolean removed = companion.brain().memoryStore().peek(WaypointMemory.TYPE)
				.map(wm -> wm.removeWaypoint(name))
				.orElse(false);
		if (!removed) {
			ctx.getSource().sendFailure(Component.translatable("message.soulmate.waypoint.not_found", name));
			return 0;
		}
		companion.syncStateToManagerNow();
		ctx.getSource().sendSuccess(() -> Component.translatable("message.soulmate.waypoint.removed", name), false);
		return 1;
	}

	private static int runWaypointList(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(ctx.getSource().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("message.soulmate.command.no_companion"));
			return 0;
		}
		Map<String, WaypointMemory.Waypoint> wps = companion.brain().memoryStore().peek(WaypointMemory.TYPE)
				.map(WaypointMemory::allInActiveDimension)
				.orElse(Map.of());
		if (wps.isEmpty()) {
			ctx.getSource().sendSuccess(() -> Component.translatable("message.soulmate.waypoint.empty"), false);
			return 0;
		}
		StringBuilder sb = new StringBuilder();
		for (WaypointMemory.Waypoint wp : wps.values()) {
			if (!sb.isEmpty()) {
				sb.append(", ");
			}
			sb.append(wp.name()).append(" (").append(wp.pos().x()).append(',').append(wp.pos().y()).append(',').append(wp.pos().z()).append(')');
		}
		String listText = sb.toString();
		ctx.getSource().sendSuccess(() -> Component.translatable("message.soulmate.waypoint.list", listText), false);
		return wps.size();
	}

	private static int runWaypointGoto(CommandContext<CommandSourceStack> ctx, String name) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(ctx.getSource().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("message.soulmate.command.no_companion"));
			return 0;
		}
		Optional<WaypointMemory.Waypoint> wpOpt = companion.brain().memoryStore().peek(WaypointMemory.TYPE)
				.flatMap(wm -> wm.getWaypoint(name));
		if (wpOpt.isEmpty()) {
			ctx.getSource().sendFailure(Component.translatable("message.soulmate.waypoint.not_found", name));
			return 0;
		}
		companion.gotoWaypoint(player, wpOpt.get());
		return 1;
	}

	private static int runSay(CommandContext<CommandSourceStack> ctx, String message) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.player_only"));
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(ctx.getSource().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("message.soulmate.command.no_companion"));
			return 0;
		}
		player.sendSystemMessage(Component.literal("[" + player.getName().getString() + " -> " + companion.profile().name() + "] " + message)
				.withStyle(net.minecraft.ChatFormatting.GRAY));
		return DialogueService.submitPlayerMessage(player, companion, message) ? 1 : 0;
	}

	private static int runAiStatus(CommandContext<CommandSourceStack> ctx) {
		SoulMateConfig cfg = SoulMateConfig.current();
		var providers = SoulMateRegistriesImpl.instance().dialogueProviders().allOrdered();
		StringBuilder sb = new StringBuilder("[SoulMate AI] mode=").append(cfg.aiMode())
				.append(", timeout=").append(cfg.aiTimeoutSeconds()).append("s");
		for (var p : providers) {
			sb.append("\n  - ").append(p.id()).append(" [mode=").append(p.modeKey())
					.append(", prio=").append(p.priority())
					.append(", available=").append(p.isAvailable()).append(']');
		}
		String out = sb.toString();
		ctx.getSource().sendSuccess(() -> Component.literal(out), false);
		return 1;
	}

	private static int runAnimPreview(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.player_only"));
			return 0;
		}
		SoulMateNetworking.sendOpenAnimPreview(player);
		return 1;
	}

	private static int runAnimPlay(CommandContext<CommandSourceStack> ctx, Identifier clipId) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.translatable("command.soulmate.player_only"));
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(ctx.getSource().getServer()).resolveExistingCompanion(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.translatable("message.soulmate.command.no_companion"));
			return 0;
		}
		SoulMateNetworking.broadcastPlayClip(companion, clipId, 2.2f, 1.0f);
		ctx.getSource().sendSuccess(() -> Component.translatable("command.soulmate.anim_playing", clipId.toString()), false);
		return 1;
	}
}
