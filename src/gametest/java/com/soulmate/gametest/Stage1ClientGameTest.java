package com.soulmate.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.state.CompanionRecord;
import com.soulmate.core.state.WorldCompanionManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Stage1ClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		UUID spawnedCompanionUuid;
		TestWorldSave savedWorld;

		// 1. Enter a brand-new singleplayer world and verify 10-tick auto-spawn, BT execution, and following.
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			savedWorld = singleplayer.getWorldSave();

			// Wait for the 10-tick delayed auto-spawn after JOIN
			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				return WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID())
						.isPresent();
			}, 200);

			// Allow several BT ticks + sensor updates to run
			context.waitTicks(20);

			spawnedCompanionUuid = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				assertTrue(player != null, "Expected a logged-in singleplayer player");

				WorldCompanionManager manager = WorldCompanionManager.get(server);
				CompanionRecord record = manager.getRecord(player.getUUID()).orElseThrow();
				CompanionEntity companion = manager.findLoadedCompanion(server, player.getUUID()).orElseThrow();

				List<? extends CompanionEntity> allCompanions =
						player.level().getEntities(SoulMateEntities.COMPANION, e -> true);
				assertTrue(allCompanions.size() == 1,
						"Expected exactly 1 companion in world, found " + allCompanions.size());
				assertTrue(companion.generationId() == 1,
						"Expected generation 1 on initial spawn, got " + companion.generationId());

				long gameTime = companion.level().getGameTime();
				Map<Identifier, String> bb = companion.btRunner().blackboard().snapshot(gameTime);
				assertTrue(Boolean.TRUE.equals(
						companion.btRunner().blackboard().get(CompanionMemoryKeys.OWNER_PRESENT, gameTime).orElse(false)),
						"Expected OWNER_PRESENT=true in Blackboard, snapshot=" + bb);
				assertTrue(companion.btRunner().debugger().activeBranchId() != null,
						"Expected an active BT branch to be recorded by BtDebugger");

				// Execute /companion debug as the player and verify it returns success (> 0)
				int debugResult = executeCommand(server, player, "companion debug");
				assertTrue(debugResult == 1, "Expected /companion debug to return 1, got " + debugResult);

				SoulMateMod.LOGGER.info(
						"[Stage1GameTest] Initial spawn verified: uuid={}, activeBranch={}, bb={}",
						record.companionUuid(), companion.btRunner().debugger().activeBranchId(), bb);
				return record.companionUuid();
			});

			// Move player ~10 blocks away on surface to trigger FollowOwnerNode
			double initialDistSq = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				int targetX = player.getBlockX() + 10;
				int targetZ = player.getBlockZ();
				int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, targetX, targetZ);
				player.teleportTo(targetX + 0.5, surfaceY + 0.1, targetZ + 0.5);

				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				return companion.distanceToSqr(player);
			});

			// Let FollowOwnerNode navigate toward the player
			context.waitTicks(50);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				double afterDistSq = companion.distanceToSqr(player);
				SoulMateMod.LOGGER.info(
						"[Stage1GameTest] Follow check: distSq before={}, after={}, activeBranch={}",
						String.format("%.2f", initialDistSq),
						String.format("%.2f", afterDistSq),
						companion.btRunner().debugger().activeBranchId());
				assertTrue(afterDistSq < initialDistSq,
						"Expected companion to move closer to owner (before=" + initialDistSq + ", after=" + afterDistSq + ")");

				// Verify /companion recall succeeds
				int recallResult = executeCommand(server, player, "companion recall");
				assertTrue(recallResult == 1, "Expected /companion recall to return 1, got " + recallResult);
			});

			context.takeScreenshot("stage1_companion_in_world");
		}

		// 2. Reopen the exact same world save and verify persistence with 0 duplicates.
		try (TestSingleplayerContext reopened = savedWorld.open()) {
			context.waitTicks(25);

			reopened.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				assertTrue(player != null, "Expected player after world reload");

				WorldCompanionManager manager = WorldCompanionManager.get(server);
				CompanionRecord record = manager.getRecord(player.getUUID()).orElseThrow();
				CompanionEntity companion = manager.findLoadedCompanion(server, player.getUUID()).orElseThrow();

				List<? extends CompanionEntity> allCompanions =
						player.level().getEntities(SoulMateEntities.COMPANION, e -> true);
				assertTrue(allCompanions.size() == 1,
						"Expected exactly 1 companion after reload (no duplicates), found " + allCompanions.size());
				assertTrue(spawnedCompanionUuid.equals(record.companionUuid()),
						"Expected persisted companion UUID " + spawnedCompanionUuid + " but got " + record.companionUuid());
				assertTrue(spawnedCompanionUuid.equals(companion.getUUID()),
						"Expected loaded entity UUID to match saved companion UUID");

				SoulMateMod.LOGGER.info(
						"[Stage1GameTest] Persistence verified after reload: uuid={}, gen={}, count={}",
						companion.getUUID(), companion.generationId(), allCompanions.size());
			});
		}
	}

	private static int executeCommand(
			net.minecraft.server.MinecraftServer server,
			ServerPlayer player,
			String command) {
		try {
			return server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack());
		} catch (CommandSyntaxException e) {
			throw new AssertionError("Command failed: /" + command, e);
		}
	}

	private static ServerPlayer firstPlayer(net.minecraft.server.MinecraftServer server) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		return players.isEmpty() ? null : players.get(0);
	}

	private static void assertTrue(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("[Stage1ClientGameTest] " + message);
		}
	}
}
