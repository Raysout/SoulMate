package com.soulmate.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.sensor.CompanionMemoryKeys;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.appearance.SkinRef;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.client.screen.CompanionMenuScreen;
import com.soulmate.client.screen.OnboardingScreen;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.skin.SkinValidator;
import com.soulmate.core.state.CompanionRecord;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.network.CancelTaskC2SPayload;
import com.soulmate.network.IssueTaskC2SPayload;
import com.soulmate.network.SaveProfileC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.UploadSkinC2SPayload;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Stage1ClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		UUID spawnedCompanionUuid;
		TestWorldSave savedWorld;
		Identifier customVoiceId = installTemporaryCustomVoicePack();

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			savedWorld = singleplayer.getWorldSave();

			// === STAGE 2: Onboarding, custom skin, female model, custom voice ===
			context.waitForScreen(OnboardingScreen.class);
			context.waitTicks(5);
			context.takeScreenshot("stage2_onboarding_screen");

			byte[] customSkinPng = generateTestSlimSkinPng();
			SkinValidator.ValidatedSkin validatedSkin =
					SkinValidator.validateAndNormalize(customSkinPng, SkinValidator.MAX_DISK_BYTES);
			assertTrue(validatedSkin.detectedModel() == SkinModelType.SLIM, "Expected SLIM model detection");

			ProfileComponent femaleProfile = new ProfileComponent(
					"Luna",
					ProfileComponent.GENDER_FEMALE,
					customVoiceId,
					new SkinRef(ProfileComponent.SKIN_SOURCE_FILE, validatedSkin.sha256Hex(), SkinModelType.SLIM),
					true);

			context.runOnClient(mc -> {
				ClientPlayNetworking.send(new UploadSkinC2SPayload(
						SoulMateNetworking.PROTOCOL_VERSION, validatedSkin.pngBytes()));
				ClientPlayNetworking.send(new SaveProfileC2SPayload(
						SoulMateNetworking.PROTOCOL_VERSION, femaleProfile));
				mc.gui.setScreen(null);
			});

			context.waitTicks(20);

			spawnedCompanionUuid = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				WorldCompanionManager manager = WorldCompanionManager.get(server);
				CompanionRecord record = manager.getRecord(player.getUUID()).orElseThrow();
				CompanionEntity companion = manager.findLoadedCompanion(server, player.getUUID()).orElseThrow();

				assertTrue(companion.profile().configured(), "Companion profile must be configured");
				assertTrue("Luna".equals(companion.profile().name()), "Expected name 'Luna'");
				assertTrue(ServerSkinStorage.load(server, validatedSkin.sha256Hex()).isPresent(), "Skin must be persisted");
				CompanionVoiceService.play(companion, VoiceEvent.AGREE);

				assertTrue(executeCommand(server, player, "companion debug") == 1, "/companion debug failed");
				assertTrue(executeCommand(server, player, "companion voices") >= 3, "/companion voices failed");
				return record.companionUuid();
			});

			// === STAGE 3A: Dynamic Orders Menu UI ===
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				assertTrue(executeCommand(server, player, "companion menu") == 1, "/companion menu failed");
			});
			context.waitForScreen(CompanionMenuScreen.class);
			context.waitTicks(5);
			context.takeScreenshot("stage3_orders_menu");
			context.runOnClient(mc -> mc.gui.setScreen(null));

			// === STAGE 3B: ChopWoodTask + Anti-Griefing (natural tree chopped, player log house untouched!) ===
			BlockPos[] treeAndHouse = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();

				companion.inventory().addItem(new ItemStack(Items.IRON_AXE));
				companion.inventory().addItem(new ItemStack(Items.IRON_PICKAXE));

				BlockPos base = player.blockPosition();
				// Natural oak tree 4 blocks east (trunk + natural non-persistent oak leaves)
				BlockPos treeLog0 = base.offset(4, 0, 0);
				BlockPos treeLog1 = base.offset(4, 1, 0);
				BlockPos treeLog2 = base.offset(4, 2, 0);
				level.setBlock(treeLog0, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(treeLog1, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(treeLog2, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(treeLog2.above(),
						Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false), Block.UPDATE_ALL);
				level.setBlock(treeLog2.east(),
						Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false), Block.UPDATE_ALL);

				// Player wooden house pillar 4 blocks west (logs WITHOUT natural leaves -> MUST NOT BE CHOPPED!)
				BlockPos houseLog = base.offset(-4, 0, 0);
				level.setBlock(houseLog, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(houseLog.above(), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);

				return new BlockPos[] {treeLog0, houseLog};
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, ChopWoodTask.ID, Map.of("count", "2"))));

			// Wait for packet arrival + ChopWoodTask completion
			waitForTaskStartedAndCompleted(singleplayer, ChopWoodTask.ID, 360);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				assertTrue(level.getBlockState(treeAndHouse[0]).isAir(),
						"Expected natural tree log to be chopped by ChopWoodTask");
				assertTrue(level.getBlockState(treeAndHouse[1]).is(Blocks.OAK_LOG),
						"Anti-griefing FAILED: player's house log (no natural leaves) must stay untouched!");
				int ownerLogs = player.getInventory().countItem(Items.OAK_LOG);
				assertTrue(ownerLogs >= 1, "Expected owner to receive chopped oak logs, got " + ownerLogs);
				SoulMateMod.LOGGER.info("[Stage3GameTest] ChopWood verified: ownerLogs={}, houseIntact=true", ownerLogs);
			});

			// === STAGE 3C: FindFoodTask ===
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				BlockPos dropPos = player.blockPosition().offset(3, 0, 3);
				level.addFreshEntity(new ItemEntity(
						level, dropPos.getX() + 0.5, dropPos.getY() + 0.3, dropPos.getZ() + 0.5,
						new ItemStack(Items.APPLE, 3)));
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, FindFoodTask.ID, Map.of("count", "2"))));

			waitForTaskStartedAndCompleted(singleplayer, FindFoodTask.ID, 300);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				int apples = player.getInventory().countItem(Items.APPLE);
				assertTrue(apples >= 2, "Expected FindFoodTask to gather & deliver apples, got " + apples);
				SoulMateMod.LOGGER.info("[Stage3GameTest] FindFood verified: ownerApples={}", apples);
			});

			// === STAGE 3D: MineBlocksTask (stone + iron pickaxe) ===
			BlockPos stonePos = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				BlockPos s1 = player.blockPosition().offset(0, 0, -4);
				BlockPos s2 = player.blockPosition().offset(1, 0, -4);
				level.setBlock(s1, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(s2, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				return s1;
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					MineBlocksTask.ID,
					Map.of("target", "minecraft:stone", "count", "2"))));

			waitForTaskStartedAndCompleted(singleplayer, MineBlocksTask.ID, 360);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				assertTrue(level.getBlockState(stonePos).isAir(), "Expected stone block to be mined");
				int cobble = player.getInventory().countItem(Items.COBBLESTONE);
				assertTrue(cobble >= 1, "Expected owner to receive mined cobblestone, got " + cobble);
				SoulMateMod.LOGGER.info("[Stage3GameTest] MineBlocks verified: ownerCobble={}", cobble);
			});

			// === STAGE 3E: Cancel active order cleanly ===
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				level.setBlock(player.blockPosition().offset(0, 0, -8), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
			});
			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					MineBlocksTask.ID,
					Map.of("target", "minecraft:stone", "count", "10"))));
			context.waitTicks(10);
			context.runOnClient(mc -> ClientPlayNetworking.send(
					new CancelTaskC2SPayload(SoulMateNetworking.PROTOCOL_VERSION)));
			context.waitTicks(10);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(companion.taskQueue().activeTask().isEmpty(), "Expected cancelled task to clear cleanly");
				SoulMateMod.LOGGER.info("[Stage3GameTest] CancelTask verified cleanly");
			});

			// === STAGE 1 REGRESSION: FollowOwner + /companion recall ===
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

			context.waitTicks(50);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(companion.distanceToSqr(player) < initialDistSq, "Expected companion to follow owner");
				assertTrue(executeCommand(server, player, "companion recall") == 1, "/companion recall failed");
			});
		}

		// === WORLD RELOAD PERSISTENCE CHECK ===
		try (TestSingleplayerContext reopened = savedWorld.open()) {
			context.waitTicks(25);
			context.runOnClient(mc -> assertTrue(!(mc.gui.screen() instanceof OnboardingScreen),
					"OnboardingScreen must NOT reopen once configured"));

			reopened.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				WorldCompanionManager manager = WorldCompanionManager.get(server);
				CompanionRecord record = manager.getRecord(player.getUUID()).orElseThrow();
				CompanionEntity companion = manager.findLoadedCompanion(server, player.getUUID()).orElseThrow();

				List<? extends CompanionEntity> allCompanions =
						player.level().getEntities(SoulMateEntities.COMPANION, e -> true);
				assertTrue(allCompanions.size() == 1, "Expected 1 companion after reload");
				assertTrue(spawnedCompanionUuid.equals(record.companionUuid()), "UUID must persist");
				assertTrue("Luna".equals(companion.profile().name()), "Profile name must persist");
				assertTrue(companion.taskQueue().activeTask().isEmpty(), "Task queue should reset cleanly on reload");

				SoulMateMod.LOGGER.info(
						"[Stage3GameTest] Full Stage 1-3 reload persistence verified: uuid={}, name='{}', count={}",
						companion.getUUID(), companion.profile().name(), allCompanions.size());
			});
		}
	}

	private static Identifier installTemporaryCustomVoicePack() {
		try {
			Path packDir = SoulMateMod.customVoicesDir().resolve("test_custom");
			Files.createDirectories(packDir);
			try (InputStream in = Stage1ClientGameTest.class.getResourceAsStream(
					"/assets/soulmate/sounds/voice/female/greeting.ogg")) {
				assertTrue(in != null, "Bundled female/greeting.ogg must exist");
				byte[] ogg = in.readAllBytes();
				Files.write(packDir.resolve("greeting.ogg"), ogg);
				Files.write(packDir.resolve("agree.ogg"), ogg);
			}
			Files.writeString(packDir.resolve("pack.json"),
					"{\"displayName\": \"Test Custom Voice\", \"gender\": \"soulmate:female\"}",
					StandardCharsets.UTF_8);
			CustomVoicePackLoader.scanAndRegister(
					SoulMateMod.customVoicesDir(), SoulMateRegistriesImpl.instance().voicePacks());
			return SoulMateMod.id("custom_voice/test_custom");
		} catch (Exception e) {
			throw new AssertionError("Failed to prepare temporary custom voice pack", e);
		}
	}

	private static byte[] generateTestSlimSkinPng() {
		try {
			BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = img.createGraphics();
			g.setColor(new Color(245, 206, 180, 255));
			g.fillRect(0, 0, 32, 16);
			g.fillRect(40, 16, 14, 16);
			g.fillRect(32, 48, 14, 16);
			g.setColor(new Color(45, 160, 175, 255));
			g.fillRect(16, 16, 24, 16);
			g.setColor(new Color(48, 52, 96, 255));
			g.fillRect(0, 16, 16, 16);
			g.fillRect(16, 48, 16, 16);
			g.setColor(new Color(230, 175, 65, 255));
			g.fillRect(32, 0, 32, 10);
			g.setColor(new Color(240, 220, 120, 255));
			g.fillRect(19, 36, 8, 4);
			g.setColor(new Color(30, 60, 140, 255));
			g.fillRect(9, 11, 2, 2);
			g.fillRect(13, 11, 2, 2);
			g.dispose();

			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(img, "PNG", out);
			return out.toByteArray();
		} catch (Exception e) {
			throw new AssertionError("Failed to generate test skin PNG", e);
		}
	}

	private static void waitForTaskStartedAndCompleted(
			TestSingleplayerContext singleplayer, Identifier expectedTaskId, int timeoutTicks) {
		// First wait until the C2S packet starts the task on the server
		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.taskQueue().activeTask()
					.map(t -> expectedTaskId.equals(t.taskId())).orElse(false);
		}, 60);

		// Then wait until the BT subtree finishes and clears the active task
		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.taskQueue().activeTask().isEmpty();
		}, timeoutTicks);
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
			throw new AssertionError("[Stage3ClientGameTest] " + message);
		}
	}
}
