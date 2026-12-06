package com.soulmate.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.bt.engine.BtDebugger;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.state.CompanionRecord;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class CompanionCommands {
	private CompanionCommands() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("companion")
				.then(Commands.literal("debug").executes(CompanionCommands::runDebug))
				.then(Commands.literal("recall").executes(CompanionCommands::runRecall))
				.then(Commands.literal("customize").executes(CompanionCommands::runCustomize))
				.then(Commands.literal("menu").executes(CompanionCommands::runMenu))
				.then(Commands.literal("inventory").executes(CompanionCommands::runInventory))
				.then(Commands.literal("pathdebug").executes(CompanionCommands::runPathDebug))
				.then(Commands.literal("cancel").executes(CompanionCommands::runCancel))
				.then(Commands.literal("voices").executes(CompanionCommands::runVoices))
				.then(Commands.literal("ask")
						.then(Commands.argument("requestId", StringArgumentType.string())
								.executes(ctx -> runAsk(ctx, null, null))
								.then(Commands.argument("arg1", StringArgumentType.string())
										.executes(ctx -> runAsk(ctx, StringArgumentType.getString(ctx, "arg1"), null))
										.then(Commands.argument("arg2", StringArgumentType.string())
												.executes(ctx -> runAsk(
														ctx,
														StringArgumentType.getString(ctx, "arg1"),
														StringArgumentType.getString(ctx, "arg2")))))))
				.then(Commands.literal("task")
						.then(Commands.argument("taskId", StringArgumentType.string())
								.executes(ctx -> runTask(ctx, null, null))
								.then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
										.executes(ctx -> runTask(ctx, IntegerArgumentType.getInteger(ctx, "count"), null))
										.then(Commands.argument("target", StringArgumentType.string())
												.executes(ctx -> runTask(
														ctx,
														IntegerArgumentType.getInteger(ctx, "count"),
														StringArgumentType.getString(ctx, "target"))))))));
	}

	private static int runDebug(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.literal("This command must be run by a player."));
			return 0;
		}
		WorldCompanionManager manager = WorldCompanionManager.get(player.level().getServer());
		Optional<CompanionRecord> recordOpt = manager.getRecord(player.getUUID());
		if (recordOpt.isEmpty()) {
			ctx.getSource().sendSuccess(() -> Component.literal("[SoulMate] No companion record found for you yet."), false);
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
			BehaviorTreeRunner runner = companion.btRunner();
			BtDebugger dbg = runner.debugger();
			long gameTime = companion.level().getGameTime();
			sb.append("  Active Task: ").append(companion.taskQueue().activeTask()
					.map(t -> t.taskId() + " " + t.params()).orElse("none"))
					.append(" | Request: ").append(companion.requestQueue().activeRequest()
							.map(r -> r.instance().requestId().toString()).orElse("none"))
					.append(" | Bag: ").append(companion.inventory().countTotalItems()).append(" item(s)\n");
			sb.append("  Active Branch: ").append(dbg.activeBranchId()).append(" (").append(dbg.activeNodeName()).append(")\n");
			sb.append("  Status: ").append(dbg.lastStatus())
					.append(" | LOD: ").append(dbg.currentLodInterval()).append("t")
					.append(" | dt: ").append(dbg.lastDeltaTicks()).append("t\n");
			sb.append("  AStar: ").append(companion.navigationService().debugSummary()).append('\n');
			Map<Identifier, String> bb = runner.blackboard().snapshot(gameTime);
			sb.append("  Blackboard (").append(bb.size()).append("): ").append(bb);
		} else {
			sb.append("  LastPos: ").append(record.lastPos().map(Object::toString).orElse("unknown"));
		}

		String message = sb.toString();
		ctx.getSource().sendSuccess(() -> Component.literal(message), false);
		return 1;
	}

	private static int runRecall(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).recallCompanion(player);
		ctx.getSource().sendSuccess(
				() -> Component.literal("[SoulMate] Recalled companion " + companion.getUUID()
						+ " (gen " + companion.generationId() + ") to your position."),
				false);
		return 1;
	}

	private static int runCustomize(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).ensureCompanionForPlayer(player);
		if (companion == null) {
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
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).ensureCompanionForPlayer(player);
		if (companion == null) {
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
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).ensureCompanionForPlayer(player);
		if (companion == null) {
			return 0;
		}
		return companion.openInventoryMenu(player) ? 1 : 0;
	}

	private static int runPathDebug(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).ensureCompanionForPlayer(player);
		if (companion == null) {
			return 0;
		}
		boolean enabled = companion.navigationService().togglePathDebug();
		ctx.getSource().sendSuccess(
				() -> Component.literal("[SoulMate] A* path debug particles: " + (enabled ? "ON" : "OFF")), false);
		return 1;
	}

	private static int runCancel(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		Optional<CompanionEntity> loaded = WorldCompanionManager.get(player.level().getServer())
				.findLoadedCompanion(player.level().getServer(), player.getUUID());
		if (loaded.isEmpty()) {
			return 0;
		}
		loaded.get().cancelOrders(player);
		return 1;
	}

	private static int runTask(CommandContext<CommandSourceStack> ctx, Integer count, String target) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		String rawId = StringArgumentType.getString(ctx, "taskId").trim();
		Identifier taskId = rawId.indexOf(':') >= 0 ? Identifier.tryParse(rawId) : SoulMateMod.id(rawId);
		if (taskId == null) {
			ctx.getSource().sendFailure(Component.literal("[SoulMate] Invalid task ID: " + rawId));
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).ensureCompanionForPlayer(player);
		if (companion == null) {
			return 0;
		}
		Map<String, String> params = new HashMap<>();
		if (count != null) {
			params.put("count", Integer.toString(count));
		}
		if (target != null && !target.isBlank()) {
			params.put("target", target);
		}
		boolean ok = companion.issueOrder(player, taskId, params);
		if (!ok) {
			ctx.getSource().sendFailure(Component.literal("[SoulMate] Unknown task: " + taskId));
			return 0;
		}
		return 1;
	}

	private static int runAsk(CommandContext<CommandSourceStack> ctx, String arg1, String arg2) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return 0;
		}
		String rawId = StringArgumentType.getString(ctx, "requestId").trim();
		Identifier reqId = rawId.indexOf(':') >= 0 ? Identifier.tryParse(rawId) : SoulMateMod.id(rawId);
		if (reqId == null) {
			ctx.getSource().sendFailure(Component.literal("[SoulMate] Invalid request ID: " + rawId));
			return 0;
		}
		Optional<CompanionRequestHandler> handlerOpt = SoulMateRegistriesImpl.instance().requests().get(reqId);
		if (handlerOpt.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("[SoulMate] Unknown request: " + reqId));
			return 0;
		}
		CompanionEntity companion = WorldCompanionManager.get(player.level().getServer()).ensureCompanionForPlayer(player);
		if (companion == null) {
			return 0;
		}
		Map<String, String> params = new HashMap<>();
		List<TaskParamSpec> specs = handlerOpt.get().parameters();
		if (arg1 != null && !specs.isEmpty()) {
			params.put(specs.get(0).name(), arg1);
		}
		if (arg2 != null && specs.size() > 1) {
			params.put(specs.get(1).name(), arg2);
		}
		return companion.submitRequest(player, reqId, params).isPresent() ? 1 : 0;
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
}
