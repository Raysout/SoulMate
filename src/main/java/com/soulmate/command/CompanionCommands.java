package com.soulmate.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.bt.engine.BtDebugger;
import com.soulmate.api.appearance.VoicePack;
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
				.then(Commands.literal("voices").executes(CompanionCommands::runVoices)));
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
				.append(" | voice=").append(profile.voicePackId())
				.append(" | skin=").append(profile.skinRef().sourceId()).append(':').append(profile.skinRef().value())
				.append(" (").append(profile.skinRef().modelType()).append(")\n");
		sb.append("  State: ").append(record.state()).append(" | Loaded: ").append(loadedOpt.isPresent()).append('\n');

		if (loadedOpt.isPresent()) {
			CompanionEntity companion = loadedOpt.get();
			BehaviorTreeRunner runner = companion.btRunner();
			BtDebugger dbg = runner.debugger();
			long gameTime = companion.level().getGameTime();
			sb.append("  Active Branch: ").append(dbg.activeBranchId()).append(" (").append(dbg.activeNodeName()).append(")\n");
			sb.append("  Status: ").append(dbg.lastStatus())
					.append(" | LOD: ").append(dbg.currentLodInterval()).append("t")
					.append(" | dt: ").append(dbg.lastDeltaTicks()).append("t\n");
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
			ctx.getSource().sendFailure(Component.literal("This command must be run by a player."));
			return 0;
		}
		WorldCompanionManager manager = WorldCompanionManager.get(player.level().getServer());
		CompanionEntity companion = manager.recallCompanion(player);
		ctx.getSource().sendSuccess(
				() -> Component.literal("[SoulMate] Recalled companion " + companion.getUUID()
						+ " (gen " + companion.generationId() + ") to your position."),
				false);
		return 1;
	}

	private static int runCustomize(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.literal("This command must be run by a player."));
			return 0;
		}
		WorldCompanionManager manager = WorldCompanionManager.get(player.level().getServer());
		CompanionEntity companion = manager.ensureCompanionForPlayer(player);
		if (companion == null) {
			ctx.getSource().sendFailure(Component.literal("[SoulMate] Companion is currently respawning."));
			return 0;
		}
		SoulMateNetworking.sendOpenOnboarding(player, companion);
		return 1;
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
