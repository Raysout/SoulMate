package com.soulmate.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.appearance.SkinRef;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.client.screen.CompanionMenuScreen;
import com.soulmate.client.screen.OnboardingScreen;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.skin.SkinValidator;
import com.soulmate.core.state.CompanionRecord;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.core.world.ReflexPerceptionService;
import com.soulmate.feature.requests.AskForHelpRequest;
import com.soulmate.feature.requests.AskForItemRequest;
import com.soulmate.feature.requests.AskToGatherRequest;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.network.CancelTaskC2SPayload;
import com.soulmate.network.IssueTaskC2SPayload;
import com.soulmate.network.OpenInventoryC2SPayload;
import com.soulmate.network.SaveProfileC2SPayload;
import com.soulmate.network.SetStanceC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.SubmitRequestC2SPayload;
import com.soulmate.network.UploadSkinC2SPayload;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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
		float[] trustBeforeReload = new float[1];
		int[] foodBeforeReload = new int[1];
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

			// === STAGE 3A & 4A: Dynamic Companion Menu UI (Orders + Ask tabs) ===
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				assertTrue(executeCommand(server, player, "companion menu") == 1, "/companion menu failed");
			});
			context.waitForScreen(CompanionMenuScreen.class);
			context.waitTicks(5);
			context.takeScreenshot("stage3_orders_menu");
			context.runOnClient(mc -> {
				if (mc.gui.screen() instanceof CompanionMenuScreen menu) {
					menu.selectTab(CompanionMenuScreen.Tab.ASK);
				}
			});
			context.waitTicks(5);
			context.takeScreenshot("stage4_ask_menu");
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
				// Tall 5-block natural oak tree 4 blocks east (trunk y+0..y+4 + natural non-persistent oak leaves)
				BlockPos treeLog0 = base.offset(4, 0, 0);
				BlockPos treeLog1 = base.offset(4, 1, 0);
				BlockPos treeLog2 = base.offset(4, 2, 0);
				BlockPos treeLog3 = base.offset(4, 3, 0);
				BlockPos treeLog4 = base.offset(4, 4, 0);
				level.setBlock(treeLog0, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(treeLog1, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(treeLog2, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(treeLog3, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(treeLog4, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(treeLog4.above(),
						Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false), Block.UPDATE_ALL);
				level.setBlock(treeLog4.east(),
						Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false), Block.UPDATE_ALL);

				// Player wooden house pillar 4 blocks west (logs WITHOUT natural leaves -> MUST NOT BE CHOPPED!)
				BlockPos houseLog = base.offset(-4, 0, 0);
				level.setBlock(houseLog, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(houseLog.above(), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);

				return new BlockPos[] {treeLog0, houseLog, treeLog4};
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, ChopWoodTask.ID, Map.of("count", "5"))));

			// Wait for packet arrival + ChopWoodTask completion (including upper logs at dy=+3 and dy=+4!)
			waitForTaskStartedAndCompleted(singleplayer, ChopWoodTask.ID, 480);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				assertTrue(level.getBlockState(treeAndHouse[0]).isAir(),
						"Expected base natural tree log to be chopped by ChopWoodTask");
				assertTrue(level.getBlockState(treeAndHouse[2]).isAir(),
						"Expected upper natural tree log (dy=+4) to be chopped without stalling");
				assertTrue(level.getBlockState(treeAndHouse[1]).is(Blocks.OAK_LOG),
						"Anti-griefing FAILED: player's house log (no natural leaves) must stay untouched!");
				int ownerLogs = player.getInventory().countItem(Items.OAK_LOG);
				assertTrue(ownerLogs >= 4, "Expected owner to receive chopped oak logs including upper trunk, got " + ownerLogs);
				SoulMateMod.LOGGER.info("[Stage3GameTest] ChopWood verified (incl. upper log dy=+4): ownerLogs={}, houseIntact=true", ownerLogs);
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

			// === STAGE 3C-2: FindFoodTask with unreachable chicken on high stone platform must NOT stall ===
			Chicken roofChicken = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				BlockPos platCenter = player.blockPosition().offset(-6, 5, 0);
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						level.setBlock(platCenter.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
					}
				}
				Chicken chicken = EntityTypes.CHICKEN.create(level, EntitySpawnReason.COMMAND);
				assertTrue(chicken != null, "Failed to spawn test chicken");
				chicken.setPos(platCenter.getX() + 0.5, platCenter.getY() + 1.0, platCenter.getZ() + 0.5);
				chicken.setNoAi(true);
				level.addFreshEntity(chicken);
				return chicken;
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, FindFoodTask.ID, Map.of("count", "2"))));
			context.waitTicks(15);

			// Wait until FindFood either skips the unreachable roof chicken immediately or fails cleanly (must NOT hang!)
			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && companion.taskQueue().activeTask().isEmpty();
			}, 160);

			singleplayer.getServer().runOnServer(server -> {
				roofChicken.discard();
				SoulMateMod.LOGGER.info("[Stage3GameTest] FindFood unreachable-roof-chicken anti-stall verified cleanly");
			});

			// === STAGE 3D: MineBlocksTask (stone + anti-xray buried dirt under grass_block) ===
			BlockPos[] mineTargets = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				BlockPos s1 = player.blockPosition().offset(0, 0, -4);
				BlockPos s2 = player.blockPosition().offset(1, 0, -4);
				level.setBlock(s1, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(s2, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);

				// Buried dirt underneath grass_block (in flat world y=-61 is already dirt under y=-60 grass_block;
				// verify buried dirt at (0, -2, -4) under grass_block at (0, -1, -4) is NEVER broken through grass!)
				BlockPos buriedDirt = player.blockPosition().offset(0, -2, -3);
				BlockPos grassCap = buriedDirt.above();
				level.setBlock(buriedDirt, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(grassCap, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
				BlockPos exposedDirt = player.blockPosition().offset(2, 0, -3);
				level.setBlock(exposedDirt, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
				return new BlockPos[] {s1, buriedDirt, grassCap, exposedDirt};
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					MineBlocksTask.ID,
					Map.of("target", "minecraft:stone", "count", "2"))));

			waitForTaskStartedAndCompleted(singleplayer, MineBlocksTask.ID, 360);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				assertTrue(level.getBlockState(mineTargets[0]).isAir(), "Expected stone block to be mined");
				int cobble = player.getInventory().countItem(Items.COBBLESTONE);
				assertTrue(cobble >= 1, "Expected owner to receive mined cobblestone, got " + cobble);
				SoulMateMod.LOGGER.info("[Stage3GameTest] MineBlocks verified: ownerCobble={}", cobble);
			});

			// MineBlocks(minecraft:dirt, 2): MUST mine contiguous exposed dirt #1 AND dirt #2 directly behind it
			// (instead of running off to a distant distractor dirt block!) AND never break buried dirt through grass!
			BlockPos[] dirtPair = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				// Restore any sheep-eaten grass blocks on the superflat surface so only the controlled dirt targets are exposed
				BlockPos pPos = player.blockPosition();
				for (int dx = -12; dx <= 12; dx++) {
					for (int dz = -12; dz <= 12; dz++) {
						BlockPos floor = pPos.offset(dx, -1, dz);
						if (level.getBlockState(floor).is(Blocks.DIRT)) {
							level.setBlock(floor, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
						}
					}
				}
				BlockPos frontDirt = mineTargets[3];
				BlockPos behindDirt = frontDirt.north();
				BlockPos farDistractorDirt = pPos.offset(-5, 0, -5);
				level.setBlock(frontDirt, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(behindDirt, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(farDistractorDirt, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
				return new BlockPos[] {frontDirt, behindDirt, farDistractorDirt};
			});
			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					MineBlocksTask.ID,
					Map.of("target", "minecraft:dirt", "count", "2"))));

			waitForTaskStartedAndCompleted(singleplayer, MineBlocksTask.ID, 360);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				assertTrue(level.getBlockState(dirtPair[0]).isAir(), "Expected front exposed surface dirt to be mined");
				assertTrue(level.getBlockState(dirtPair[1]).isAir(),
						"Expected contiguous dirt directly behind broken dirt to be mined next (not jumping away!)");
				assertTrue(level.getBlockState(mineTargets[1]).is(Blocks.DIRT),
						"Anti-xray FAILED: buried dirt under grass_block must NOT be broken through grass!");
				assertTrue(level.getBlockState(mineTargets[2]).is(Blocks.GRASS_BLOCK),
						"Grass block covering buried dirt must remain intact!");
				level.setBlock(dirtPair[2], Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				SoulMateMod.LOGGER.info("[Stage3GameTest] MineBlocks anti-xray & contiguous-vein verified: front+behind=mined, buriedDirtUnderGrass=intact");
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

			// === STAGE 4B: AskForItemRequest (missing item -> polite decline, then present -> delivers to owner) ===
			context.runOnClient(mc -> ClientPlayNetworking.send(new SubmitRequestC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					AskForItemRequest.ID,
					Map.of("item", "minecraft:diamond", "count", "1"))));
			context.waitTicks(8);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(companion.requestQueue().activeRequest().isEmpty(),
						"Missing item request must decline immediately without hanging activeRequest");
				// Place 4 bread in companion bag for the next AskForItemRequest
				companion.inventory().addItem(new ItemStack(Items.BREAD, 4));
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new SubmitRequestC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					AskForItemRequest.ID,
					Map.of("item", "food", "count", "2"))));

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null
						&& player.getInventory().countItem(Items.BREAD) >= 2
						&& companion.requestQueue().activeRequest().isEmpty();
			}, 240);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				int ownerBread = player.getInventory().countItem(Items.BREAD);
				int bagBread = companion.inventory().countMatchingItems("minecraft:bread");
				assertTrue(ownerBread >= 2, "Expected AskForItemRequest to hand over 2 bread, got " + ownerBread);
				assertTrue(bagBread == 2, "Expected 2 bread remaining in companion bag, got " + bagBread);
				SoulMateMod.LOGGER.info("[Stage4GameTest] AskForItem verified: ownerBread={}, bagBread={}", ownerBread, bagBread);
			});

			// === STAGE 4C: AskForHelpRequest (priority 200 hurries to owner and finishes cleanly) ===
			context.runOnClient(mc -> ClientPlayNetworking.send(new SubmitRequestC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					AskForHelpRequest.ID,
					Map.of("duration", "2"))));

			waitForRequestCompleted(singleplayer, 220);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(companion.distanceToSqr(player) <= 25.0, "Expected companion near owner after AskForHelp");
				SoulMateMod.LOGGER.info("[Stage4GameTest] AskForHelp verified: distSq={}", companion.distanceToSqr(player));
			});

			// === STAGE 4D: AskToGatherRequest (bridge Request -> TaskQueue -> FindFoodTask) ===
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				BlockPos dropPos = player.blockPosition().offset(-2, 0, 2);
				level.addFreshEntity(new ItemEntity(
						level, dropPos.getX() + 0.5, dropPos.getY() + 0.3, dropPos.getZ() + 0.5,
						new ItemStack(Items.COOKED_BEEF, 2)));
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new SubmitRequestC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					AskToGatherRequest.ID,
					Map.of("resource", "food", "count", "2"))));

			waitForTaskStartedAndCompleted(singleplayer, FindFoodTask.ID, 300);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				int beef = player.getInventory().countItem(Items.COOKED_BEEF);
				int remainingBagBread = companion.inventory().countMatchingItems("minecraft:bread");
				assertTrue(beef >= 2, "Expected AskToGather(food) bridge to deliver 2 cooked beef, got " + beef);
				assertTrue(remainingBagBread == 2,
						"AskToGather must NOT dump pre-existing bag items (expected 2 bread to stay in bag, got " + remainingBagBread + ")");
				assertTrue(executeCommand(server, player, "companion ask ask_for_item diamond 1") == 1,
						"/companion ask command failed");
				SoulMateMod.LOGGER.info("[Stage4GameTest] AskToGather bridge & bag preservation verified: beef={}, keptBagBread={}",
						beef, remainingBagBread);
			});

			// === STAGE 4E: Passive item pickup & Companion Inventory GUI (ChestMenu 27-slot) ===
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				// Place companion 3.5 blocks in front of player so Player0's own pickup hitbox doesn't steal the test drop
				companion.teleportTo(player.getX(), player.getY(), player.getZ() + 3.5);
				ItemEntity drop = new ItemEntity(
						level, companion.getX(), companion.getY() + 0.2, companion.getZ(),
						new ItemStack(Items.TORCH, 3));
				drop.setNoPickUpDelay();
				level.addFreshEntity(drop);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && companion.inventory().countMatchingItems("minecraft:torch") >= 3;
			}, 40);

			context.runOnClient(mc -> ClientPlayNetworking.send(
					new OpenInventoryC2SPayload(SoulMateNetworking.PROTOCOL_VERSION)));
			context.waitForScreen(ContainerScreen.class);
			context.waitTicks(5);
			context.takeScreenshot("stage4_companion_inventory");
			context.runOnClient(mc -> mc.gui.setScreen(null));
			SoulMateMod.LOGGER.info("[Stage4GameTest] Passive pickup & 27-slot Companion Inventory GUI verified");

			// Position companion right in front of player holding its iron pickaxe to visually verify ItemInHandLayer
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.teleportTo(player.getX(), player.getY(), player.getZ() + 2.6);
				player.setYRot(0.0f);
				player.setXRot(8.0f);
			});
			context.waitTicks(8);
			context.takeScreenshot("stage4_companion_holding_tool");

			// === CORE A* OBSTACLE COURSE 1: Fence enclosure with closed OAK_FENCE_GATE (must open, pass, close behind!) ===
			BlockPos gatePos = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(executeCommand(server, player, "companion pathdebug") == 1, "/companion pathdebug failed");

				BlockPos base = player.blockPosition();
				// Build enclosed 5x5 fence pen east of player with a single closed fence gate on west wall
				BlockPos penCenter = base.offset(6, 0, 6);
				for (int dx = -2; dx <= 2; dx++) {
					for (int dz = -2; dz <= 2; dz++) {
						if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
							level.setBlock(penCenter.offset(dx, 0, dz), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
						} else {
							level.setBlock(penCenter.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
						}
					}
				}
				BlockPos gate = penCenter.offset(-2, 0, 0);
				level.setBlock(gate, Blocks.OAK_FENCE_GATE.defaultBlockState()
						.setValue(FenceGateBlock.FACING, Direction.EAST)
						.setValue(FenceGateBlock.OPEN, false), Block.UPDATE_ALL);

				// Place companion right outside gate and drop a melon slice inside the pen
				companion.teleportTo(gate.getX() - 2.0, gate.getY(), gate.getZ() + 0.5);
				ItemEntity melon = new ItemEntity(
						level, penCenter.getX() + 0.5, penCenter.getY() + 0.3, penCenter.getZ() + 0.5,
						new ItemStack(Items.MELON_SLICE, 2));
				melon.setNoPickUpDelay();
				level.addFreshEntity(melon);
				return gate;
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, FindFoodTask.ID, Map.of("count", "1"))));

			waitForTaskStartedAndCompleted(singleplayer, FindFoodTask.ID, 360);
			context.waitTicks(20); // Allow close-behind check to finalize after walking clear of gate

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				int melons = player.getInventory().countItem(Items.MELON_SLICE);
				boolean gateOpen = level.getBlockState(gatePos).getValue(FenceGateBlock.OPEN);
				assertTrue(melons >= 1, "Expected A* to pass through fence gate and deliver melon, got " + melons);
				assertTrue(!gateOpen, "Expected A* executor to CLOSE the fence gate behind after passing!");
				SoulMateMod.LOGGER.info("[AStarGameTest] FenceGate open->pass->close-behind verified: melons={}, gateClosed=true", melons);
			});

			// === CORE A* OBSTACLE COURSE 2: Sealed room with IRON_DOOR + LEVER (must flip lever, mine block, flip lever off!) ===
			BlockPos[] ironDoorSetup = singleplayer.getServer().computeOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();

				BlockPos roomCenter = player.blockPosition().offset(-8, 0, 6);
				for (int dx = -2; dx <= 2; dx++) {
					for (int dz = -2; dz <= 2; dz++) {
						for (int dy = 0; dy <= 2; dy++) {
							boolean border = Math.abs(dx) == 2 || Math.abs(dz) == 2 || dy == 2;
							level.setBlock(roomCenter.offset(dx, dy, dz),
									border ? Blocks.BEDROCK.defaultBlockState() : Blocks.AIR.defaultBlockState(),
									Block.UPDATE_ALL);
						}
					}
				}
				BlockPos doorBottom = roomCenter.offset(2, 0, 0);
				level.setBlock(doorBottom, Blocks.IRON_DOOR.defaultBlockState()
						.setValue(DoorBlock.FACING, Direction.WEST)
						.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER)
						.setValue(DoorBlock.OPEN, false), Block.UPDATE_ALL);
				level.setBlock(doorBottom.above(), Blocks.IRON_DOOR.defaultBlockState()
						.setValue(DoorBlock.FACING, Direction.WEST)
						.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)
						.setValue(DoorBlock.OPEN, false), Block.UPDATE_ALL);
				// Lever on floor directly adjacent to iron door (powers door when flipped ON)
				BlockPos leverPos = doorBottom.east();
				level.setBlock(leverPos, Blocks.LEVER.defaultBlockState()
						.setValue(LeverBlock.FACE, AttachFace.FLOOR)
						.setValue(LeverBlock.POWERED, false), Block.UPDATE_ALL);
				// Target emerald block inside the sealed bedrock room
				BlockPos emeraldPos = roomCenter.west();
				level.setBlock(emeraldPos, Blocks.EMERALD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);

				companion.teleportTo(doorBottom.getX() + 2.5, doorBottom.getY(), doorBottom.getZ() + 0.5);
				return new BlockPos[] {doorBottom, leverPos, emeraldPos};
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					MineBlocksTask.ID,
					Map.of("target", "minecraft:emerald_block", "count", "1"))));

			waitForTaskStartedAndCompleted(singleplayer, MineBlocksTask.ID, 420);
			context.waitTicks(20);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				assertTrue(level.getBlockState(ironDoorSetup[2]).isAir(),
						"Expected A* to open IRON_DOOR via LEVER and mine emerald_block inside room");
				int emeralds = player.getInventory().countItem(Items.EMERALD_BLOCK);
				assertTrue(emeralds >= 1, "Expected owner to receive mined emerald_block, got " + emeralds);
				SoulMateMod.LOGGER.info("[AStarGameTest] IronDoor+Lever traversal verified: ownerEmeraldBlocks={}", emeralds);
			});

			// === A* CORE PIT ESCAPE TEST 3: Escape 1-block-deep AND 2-block-deep 1x1 pits with 0 building blocks ===
			int[] pitOrigin = new int[3];
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.inventory().loadFromList(List.of());
				companion.navigationService().clear();

				int baseX = player.getBlockX() + 14;
				int baseZ = player.getBlockZ() + 14;
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, baseX, baseZ);
				pitOrigin[0] = baseX;
				pitOrigin[1] = baseZ;
				pitOrigin[2] = surfY;

				// Build a clean 12x9 flat grass/dirt platform (3 blocks thick) with open sky above
				for (int dx = -4; dx <= 7; dx++) {
					for (int dz = -4; dz <= 4; dz++) {
						level.setBlockAndUpdate(new BlockPos(baseX + dx, surfY - 3, baseZ + dz), Blocks.STONE.defaultBlockState());
						level.setBlockAndUpdate(new BlockPos(baseX + dx, surfY - 2, baseZ + dz), Blocks.DIRT.defaultBlockState());
						level.setBlockAndUpdate(new BlockPos(baseX + dx, surfY - 1, baseZ + dz), Blocks.GRASS_BLOCK.defaultBlockState());
						for (int dy = 0; dy <= 4; dy++) {
							level.setBlockAndUpdate(new BlockPos(baseX + dx, surfY + dy, baseZ + dz), Blocks.AIR.defaultBlockState());
						}
					}
				}
				// Dig a 1x1 1-block-deep pit at (baseX, surfY - 1, baseZ) and place owner 5.2 blocks away (> 4.5 follow trigger)
				level.setBlockAndUpdate(new BlockPos(baseX, surfY - 1, baseZ), Blocks.AIR.defaultBlockState());
				companion.teleportTo(baseX + 0.5, surfY - 1.0, baseZ + 0.5);
				player.teleportTo(baseX + 5.7, surfY + 0.1, baseZ + 0.5);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && companion.getBlockY() >= pitOrigin[2] && companion.onGround();
			}, 100);

			// Now dig a 1x1 2-block-deep dirt pit (exact video scenario: 0 placeable blocks!)
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.inventory().loadFromList(List.of());
				companion.navigationService().clear();

				int baseX = pitOrigin[0];
				int baseZ = pitOrigin[1];
				int surfY = pitOrigin[2];
				level.setBlockAndUpdate(new BlockPos(baseX, surfY - 1, baseZ), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(new BlockPos(baseX, surfY - 2, baseZ), Blocks.AIR.defaultBlockState());
				companion.teleportTo(baseX + 0.5, surfY - 2.0, baseZ + 0.5);
				player.teleportTo(baseX + 5.7, surfY + 0.1, baseZ + 0.5);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && companion.getBlockY() >= pitOrigin[2] && companion.onGround();
			}, 180);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				SoulMateMod.LOGGER.info(
						"[AStarGameTest] 1-block & 2-block pit escape verified: companionY={}, surfaceY={}",
						companion.getBlockY(), pitOrigin[2]);
			});

			// === A* CORE PILLAR_UP TEST 4: 2-block-deep bedrock pit WITH 4 dirt in bag -> MUST place block & climb out! ===
			BlockPos[] pillarPitBottom = new BlockPos[1];
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.inventory().loadFromList(List.of());
				companion.inventory().addItem(new ItemStack(Items.DIRT, 4));
				companion.navigationService().clear();

				int px = pitOrigin[0];
				int pz = pitOrigin[1] + 4;
				int surfY = pitOrigin[2];
				// Surround a 1x1x2 pit with bedrock walls so BREAK_WALK is impossible and PILLAR_UP is required
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						level.setBlockAndUpdate(new BlockPos(px + dx, surfY - 3, pz + dz), Blocks.BEDROCK.defaultBlockState());
						level.setBlockAndUpdate(new BlockPos(px + dx, surfY - 2, pz + dz), Blocks.BEDROCK.defaultBlockState());
						level.setBlockAndUpdate(new BlockPos(px + dx, surfY - 1, pz + dz), Blocks.BEDROCK.defaultBlockState());
						for (int dy = 0; dy <= 4; dy++) {
							level.setBlockAndUpdate(new BlockPos(px + dx, surfY + dy, pz + dz), Blocks.AIR.defaultBlockState());
						}
					}
				}
				pillarPitBottom[0] = new BlockPos(px, surfY - 2, pz);
				level.setBlockAndUpdate(new BlockPos(px, surfY - 1, pz), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(pillarPitBottom[0], Blocks.AIR.defaultBlockState());

				companion.teleportTo(px + 0.5, surfY - 2.0, pz + 0.5);
				player.teleportTo(px + 5.7, surfY + 0.1, pz + 0.5);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && companion.getBlockY() >= pitOrigin[2] && companion.onGround();
			}, 120);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(!level.getBlockState(pillarPitBottom[0]).isAir(),
						"Expected PILLAR_UP to place a dirt block at pit bottom " + pillarPitBottom[0]);
				SoulMateMod.LOGGER.info(
						"[AStarGameTest] PILLAR_UP bedrock pit escape verified: placedBlock={}, companionY={}, remainingDirt={}",
						level.getBlockState(pillarPitBottom[0]).getBlock(),
						companion.getBlockY(),
						companion.inventory().countPlaceableBlocks(companion));
			});

			// === A* CORE PLUS-SHAPED BEDROCK CROSS TEST 5: Exact video reproduction! ===
			// 2-block-tall '+' bedrock cross sticking out of flat ground, 1x DIRT in MAINHAND (Slot 1), 0 in bag!
			// Companion must PILLAR_UP using MAINHAND dirt, STEP_UP onto the narrow 1-block bedrock rim,
			// land solidly without slipping back into the shaft, DROP_DOWN 2 blocks, and reach the owner!
			BlockPos[] crossCenter = new BlockPos[1];
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.inventory().loadFromList(List.of());
				companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIRT, 1));
				companion.navigationService().clear();

				int cx = pitOrigin[0] + 6;
				int cz = pitOrigin[1] - 6;
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
				crossCenter[0] = new BlockPos(cx, surfY, cz);

				// Flat ground around the '+' cross
				for (int dx = -3; dx <= 8; dx++) {
					for (int dz = -3; dz <= 3; dz++) {
						level.setBlockAndUpdate(new BlockPos(cx + dx, surfY - 1, cz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
						for (int dy = 0; dy <= 5; dy++) {
							level.setBlockAndUpdate(new BlockPos(cx + dx, surfY + dy, cz + dz), Blocks.AIR.defaultBlockState());
						}
					}
				}
				// '+' shaped 2-block-tall bedrock cage around (cx, surfY, cz) (4 cardinal pillars, NO corners!)
				int[][] cardinals = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
				for (int[] d : cardinals) {
					level.setBlockAndUpdate(new BlockPos(cx + d[0], surfY, cz + d[1]), Blocks.BEDROCK.defaultBlockState());
					level.setBlockAndUpdate(new BlockPos(cx + d[0], surfY + 1, cz + d[1]), Blocks.BEDROCK.defaultBlockState());
				}
				companion.teleportTo(cx + 0.5, surfY + 0.0, cz + 0.5);
				player.teleportTo(cx + 5.5, surfY + 0.1, cz + 0.5);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && companion.distanceToSqr(player) <= 12.25;
			}, 140);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(level.getBlockState(crossCenter[0]).is(Blocks.DIRT),
						"Expected MAINHAND dirt to be placed inside '+' bedrock cross at " + crossCenter[0]);
				SoulMateMod.LOGGER.info(
						"[AStarGameTest] '+' bedrock cross + MAINHAND PILLAR_UP -> rim STEP_UP -> DROP_DOWN verified: distSq={}",
						companion.distanceToSqr(player));
			});

			// === TACTICAL MINI-BRAIN TEST 6: Tall 7-block birch tree + thick canopy with 0 building blocks ===
			// Exact reproduction of user video: companion starts with 0 dirt/blocks and a diamond axe in hand.
			// Must autonomously dig safe natural dirt (GatherScaffoldBlocksAdvisor), pillar up through canopy leaves,
			// chop the entire 7-block birch trunk (including top log at surfY+6), safely descend via DESCEND_BREAK
			// taking ZERO fall damage, and deliver the birch logs to the owner!
			BlockPos[] tallTreeTop = new BlockPos[1];
			int[] tallTreeSurfY = new int[1];
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.inventory().loadFromList(List.of());
				companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_AXE, 1));
				companion.setHealth(companion.getMaxHealth());
				companion.navigationService().clear();
				companion.navigationService().scaffolds().clear();

				// Remove any existing birch logs from player inventory for a clean count
				for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
					if (player.getInventory().getItem(i).is(Items.BIRCH_LOG)) {
						player.getInventory().setItem(i, ItemStack.EMPTY);
					}
				}

				int tx = pitOrigin[0] + 24;
				int tz = pitOrigin[1] + 24;
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz);
				tallTreeSurfY[0] = surfY;
				tallTreeTop[0] = new BlockPos(tx, surfY + 6, tz);

				// Clean flat grass pad with solid dirt underneath
				for (int dx = -6; dx <= 6; dx++) {
					for (int dz = -6; dz <= 6; dz++) {
						level.setBlockAndUpdate(new BlockPos(tx + dx, surfY - 2, tz + dz), Blocks.DIRT.defaultBlockState());
						level.setBlockAndUpdate(new BlockPos(tx + dx, surfY - 1, tz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
						for (int dy = 0; dy <= 9; dy++) {
							level.setBlockAndUpdate(new BlockPos(tx + dx, surfY + dy, tz + dz), Blocks.AIR.defaultBlockState());
						}
					}
				}
				// 7-block tall birch trunk (surfY .. surfY + 6)
				for (int dy = 0; dy <= 6; dy++) {
					level.setBlockAndUpdate(new BlockPos(tx, surfY + dy, tz), Blocks.BIRCH_LOG.defaultBlockState());
				}
				// Natural non-persistent birch leaf canopy around surfY + 4 .. surfY + 7
				var naturalBirchLeaves = Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false);
				for (int dy = 4; dy <= 6; dy++) {
					int r = (dy == 6) ? 1 : 2;
					for (int dx = -r; dx <= r; dx++) {
						for (int dz = -r; dz <= r; dz++) {
							if (dx == 0 && dz == 0) {
								continue;
							}
							level.setBlockAndUpdate(new BlockPos(tx + dx, surfY + dy, tz + dz), naturalBirchLeaves);
						}
					}
				}
				level.setBlockAndUpdate(new BlockPos(tx, surfY + 7, tz), naturalBirchLeaves);

				companion.teleportTo(tx - 2.5, surfY + 0.0, tz + 0.5);
				player.teleportTo(tx + 4.5, surfY + 0.1, tz + 0.5);
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					ChopWoodTask.ID,
					Map.of("count", "7"))));

			waitForTaskStartedAndCompleted(singleplayer, ChopWoodTask.ID, 640);

			// Allow brief settle ticks if companion is stepping off its last scaffold block
			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && companion.getBlockY() <= tallTreeSurfY[0] && companion.onGround();
			}, 120);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(level.getBlockState(tallTreeTop[0]).isAir(),
						"Expected top log of 7-block birch tree at " + tallTreeTop[0] + " to be chopped!");
				assertTrue(companion.getHealth() >= companion.getMaxHealth(),
						"Expected 0 fall damage after pillaring & safe descent, health="
								+ companion.getHealth() + "/" + companion.getMaxHealth());
				int ownerBirch = player.getInventory().countItem(Items.BIRCH_LOG);
				int bagBirch = companion.inventory().countMatchingItems("minecraft:birch_log");
				int remainingTrunk = 0;
				for (int dy = 0; dy <= 6; dy++) {
					if (level.getBlockState(tallTreeTop[0].below(6 - dy)).is(Blocks.BIRCH_LOG)) {
						remainingTrunk++;
					}
				}
				int groundBirch = level.getEntitiesOfClass(
						ItemEntity.class,
						companion.getBoundingBox().inflate(12.0, 10.0, 12.0),
						it -> it.isAlive() && it.getItem().is(Items.BIRCH_LOG)).size();
				assertTrue(ownerBirch >= 7,
						"Expected owner to receive >= 7 birch logs, got " + ownerBirch
								+ " (bagBirch=" + bagBirch + ", remainingTrunk=" + remainingTrunk
								+ ", groundBirch=" + groundBirch + ", nav=" + companion.navigationService().debugSummary() + ")");
				SoulMateMod.LOGGER.info(
						"[TacticalGameTest] Tall 7-block birch tree + canopy pillar + safe descent verified: topAir={}, hp={}/{}, ownerBirch={}, nav={}",
						level.getBlockState(tallTreeTop[0]).isAir(),
						companion.getHealth(), companion.getMaxHealth(),
						ownerBirch, companion.navigationService().debugSummary());
			});

			// === TACTICAL MINI-BRAIN TEST 7: Safe vertical descent from 6-block dirt pillar (DESCEND_BREAK) ===
			BlockPos[] pillarTop = new BlockPos[1];
			int[] pillarSurfY = new int[1];
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.inventory().loadFromList(List.of());
				companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				companion.setHealth(companion.getMaxHealth());
				companion.navigationService().clear();
				companion.navigationService().scaffolds().clear();

				int px = pitOrigin[0] + 40;
				int pz = pitOrigin[1] + 24;
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px, pz);
				pillarSurfY[0] = surfY;
				pillarTop[0] = new BlockPos(px, surfY + 5, pz);

				for (int dx = -4; dx <= 8; dx++) {
					for (int dz = -4; dz <= 4; dz++) {
						level.setBlockAndUpdate(new BlockPos(px + dx, surfY - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
						for (int dy = 0; dy <= 9; dy++) {
							level.setBlockAndUpdate(new BlockPos(px + dx, surfY + dy, pz + dz), Blocks.AIR.defaultBlockState());
						}
					}
				}
				// 6-block tall 1x1 dirt pillar (surfY .. surfY + 5), companion starts on top at surfY + 6
				for (int dy = 0; dy <= 5; dy++) {
					level.setBlockAndUpdate(new BlockPos(px, surfY + dy, pz), Blocks.DIRT.defaultBlockState());
				}
				companion.teleportTo(px + 0.5, surfY + 6.0, pz + 0.5);
				player.teleportTo(px + 6.0, surfY + 0.1, pz + 0.5);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null
						&& companion.getBlockY() <= pillarSurfY[0]
						&& companion.onGround()
						&& companion.distanceToSqr(player) <= 16.0;
			}, 260);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(level.getBlockState(pillarTop[0]).isAir(),
						"Expected top dirt block of 6-block pillar to be broken via DESCEND_BREAK");
				assertTrue(level.getBlockState(pillarTop[0].below()).isAir(),
						"Expected second dirt block of 6-block pillar to be broken via DESCEND_BREAK");
				assertTrue(companion.getHealth() >= companion.getMaxHealth(),
						"Expected ZERO fall damage descending 6-block pillar, health="
								+ companion.getHealth() + "/" + companion.getMaxHealth());
				SoulMateMod.LOGGER.info(
						"[TacticalGameTest] 6-block pillar DESCEND_BREAK verified: hp={}/{}, companionY={}, surfY={}",
						companion.getHealth(), companion.getMaxHealth(), companion.getBlockY(), pillarSurfY[0]);
			});

			// === REFLEX TEST 8 (Phase R4): ExtinguishFireReflex — burning companion sprints into nearby water ===
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.navigationService().clear();
				companion.setHealth(companion.getMaxHealth());

				int fx = pitOrigin[0] + 54;
				int fz = pitOrigin[1] + 24;
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fx, fz);
				for (int dx = -4; dx <= 8; dx++) {
					for (int dz = -4; dz <= 4; dz++) {
						level.setBlockAndUpdate(new BlockPos(fx + dx, surfY - 2, fz + dz), Blocks.DIRT.defaultBlockState());
						level.setBlockAndUpdate(new BlockPos(fx + dx, surfY - 1, fz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
						for (int dy = 0; dy <= 4; dy++) {
							level.setBlockAndUpdate(new BlockPos(fx + dx, surfY + dy, fz + dz), Blocks.AIR.defaultBlockState());
						}
					}
				}
				// 3x3 water pool 4 blocks away at (fx+4..6, surfY-1, fz-1..1)
				for (int wx = 4; wx <= 6; wx++) {
					for (int wz = -1; wz <= 1; wz++) {
						level.setBlockAndUpdate(new BlockPos(fx + wx, surfY - 1, fz + wz), Blocks.WATER.defaultBlockState());
					}
				}
				player.teleportTo(fx - 2.0, surfY + 0.1, fz + 0.5);
				companion.teleportTo(fx + 0.5, surfY + 0.0, fz + 0.5);
				companion.igniteForSeconds(10.0f);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) return false;
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && !companion.isOnFire() && companion.isInWater();
			}, 120);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(!companion.isOnFire(), "Expected ExtinguishFireReflex to extinguish companion in water");
				SoulMateMod.LOGGER.info(
						"[ReflexGameTest] ExtinguishFireReflex verified: onFire={}, inWater={}, tactical={}",
						companion.isOnFire(), companion.isInWater(), companion.navigationService().lastTacticalNote());
			});

			// === REFLEX TEST 9 (Phase R4): YieldToBuilderReflex — sidesteps when blocking owner's block placement aim ===
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.navigationService().clear();
				companion.clearFire();

				int bx = pitOrigin[0] + 68;
				int bz = pitOrigin[1] + 24;
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
				for (int dx = -4; dx <= 6; dx++) {
					for (int dz = -4; dz <= 4; dz++) {
						level.setBlockAndUpdate(new BlockPos(bx + dx, surfY - 1, bz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
						for (int dy = 0; dy <= 4; dy++) {
							level.setBlockAndUpdate(new BlockPos(bx + dx, surfY + dy, bz + dz), Blocks.AIR.defaultBlockState());
						}
					}
				}
				player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COBBLESTONE, 16));
				player.teleportTo(bx + 0.5, surfY + 0.0, bz + 0.5);
				companion.teleportTo(bx + 2.5, surfY + 0.0, bz + 0.5);
				// Aim player straight at the top face of (bx+2, surfY-1, bz) so placement cell is (bx+2, surfY, bz) where companion stands!
				player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
						new net.minecraft.world.phys.Vec3(bx + 2.5, surfY - 0.05, bz + 0.5));
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) return false;
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null
						&& !ReflexPerceptionService.isBlockingOwnerBuildAim(companion, player.level(), player);
			}, 100);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(!ReflexPerceptionService.isBlockingOwnerBuildAim(companion, player.level(), player),
						"Expected YieldToBuilderReflex to step out of owner's build placement cell");
				SoulMateMod.LOGGER.info(
						"[ReflexGameTest] YieldToBuilderReflex verified: blockingAim=false, tactical={}",
						companion.navigationService().lastTacticalNote());
			});

			// === SWIMMING TEST 10: Modern horizontal swimming (Pose.SWIMMING) + oxygen resurfacing + shore exit ===
			int[] swimOrigin = new int[3];
			boolean[] observedHorizontalSwim = new boolean[1];
			boolean[] observedResurfacing = new boolean[1];
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.navigationService().clear();
				companion.setHealth(companion.getMaxHealth());
				companion.setAirSupply(companion.getMaxAirSupply());
				player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);

				int sx = pitOrigin[0] + 72;
				int sz = pitOrigin[1] + 24;
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sx, sz);
				swimOrigin[0] = sx;
				swimOrigin[1] = surfY;
				swimOrigin[2] = sz;

				// Build a 3-block-deep, 11-block-wide river (dx = 0..10) spanning dz = -10..10 with grass banks on both sides
				// so swimming straight across is strictly shorter than walking around.
				for (int dx = -4; dx <= 15; dx++) {
					for (int dz = -10; dz <= 10; dz++) {
						level.setBlockAndUpdate(new BlockPos(sx + dx, surfY - 5, sz + dz), Blocks.STONE.defaultBlockState());
						for (int dy = 0; dy <= 4; dy++) {
							level.setBlockAndUpdate(new BlockPos(sx + dx, surfY + dy, sz + dz), Blocks.AIR.defaultBlockState());
						}
						boolean inBasin = dx >= 0 && dx <= 10;
						if (inBasin) {
							level.setBlockAndUpdate(new BlockPos(sx + dx, surfY - 4, sz + dz), Blocks.SAND.defaultBlockState());
							for (int wy = surfY - 3; wy <= surfY - 1; wy++) {
								level.setBlockAndUpdate(new BlockPos(sx + dx, wy, sz + dz), Blocks.WATER.defaultBlockState());
							}
						} else {
							for (int gy = surfY - 4; gy <= surfY - 2; gy++) {
								level.setBlockAndUpdate(new BlockPos(sx + dx, gy, sz + dz), Blocks.DIRT.defaultBlockState());
							}
							level.setBlockAndUpdate(new BlockPos(sx + dx, surfY - 1, sz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
						}
					}
				}
				companion.teleportTo(sx - 1.5, surfY + 0.05, sz + 0.5);
				player.teleportTo(sx + 14.0, surfY + 0.1, sz + 0.5);
			});

			// Wait until companion dives into the river and enters modern Pose.SWIMMING
			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				if (companion != null && companion.isInWater() && companion.isSwimming()
						&& companion.getPose() == Pose.SWIMMING) {
					observedHorizontalSwim[0] = true;
					return true;
				}
				return false;
			}, 120);

			// Trigger low oxygen mid-swim and verify companion surfaces, refills air, and crosses to the far bank
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(observedHorizontalSwim[0], "Expected companion to enter Pose.SWIMMING in deep water");
				companion.setAirSupply(60);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				if (companion == null) {
					return false;
				}
				if (companion.navigationService().swimController().isResurfacingForAir()) {
					observedResurfacing[0] = true;
				}
				return observedResurfacing[0] && companion.getAirSupply() >= 280;
			}, 140);

			// Wait for companion to re-dive and climb cleanly onto the far grass bank
			int[] swimWaitTicks = new int[1];
			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				if (companion == null) {
					return false;
				}
				boolean ok = companion.getBlockX() >= swimOrigin[0] + 10
						&& !companion.isInWater()
						&& companion.onGround()
						&& companion.getPose() == Pose.STANDING;
				if (!ok && (++swimWaitTicks[0] % 50 == 0)) {
					SoulMateMod.LOGGER.info(
							"[SwimGameTest-Diag] tick={} dx={} y={} inWater={} onGround={} pose={} air={} resurf={} nav={} brain={}",
							swimWaitTicks[0], companion.getBlockX() - swimOrigin[0], companion.getBlockY(),
							companion.isInWater(), companion.onGround(), companion.getPose(),
							companion.getAirSupply(), companion.navigationService().swimController().isResurfacingForAir(),
							companion.navigationService().debugSummary(), companion.brain().describeStateForDialogue());
				}
				return ok;
			}, 200);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(observedHorizontalSwim[0], "Companion must swim horizontally with Pose.SWIMMING");
				assertTrue(observedResurfacing[0], "Companion must resurface when oxygen drops below threshold");
				assertTrue(companion.getHealth() >= companion.getMaxHealth(),
						"Expected ZERO drowning damage, hp=" + companion.getHealth());
				assertTrue(companion.getPose() == Pose.STANDING && !companion.isSwimming(),
						"Expected companion to return cleanly to STANDING pose on far bank");
				SoulMateMod.LOGGER.info(
						"[SwimGameTest] Modern horizontal swimming + oxygen resurface + shore exit verified: x={}, y={}, hp={}/{}, air={}",
						companion.getBlockX(), companion.getBlockY(),
						companion.getHealth(), companion.getMaxHealth(), companion.getAirSupply());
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

			// === BRAIN V2 PHASE D LIVE TESTS: CareForOwner + SocialGreeting (Shift-Shift) + ShelterFromRain ===
			// 1. CareForOwnerImpulse: injured owner receives food proactively from companion's bag
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				int cx = player.getBlockX();
				int cz = player.getBlockZ();
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
				for (int dx = -6; dx <= 6; dx++) {
					for (int dz = -6; dz <= 6; dz++) {
						level.setBlockAndUpdate(new BlockPos(cx + dx, surfY - 1, cz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
						for (int dy = 0; dy <= 5; dy++) {
							level.setBlockAndUpdate(new BlockPos(cx + dx, surfY + dy, cz + dz), Blocks.AIR.defaultBlockState());
						}
					}
				}
				player.teleportTo(cx + 0.5, surfY + 0.1, cz + 0.5);
				player.setHealth(8.0f); // 40% HP -> triggers CareForOwnerImpulse
				companion.inventory().loadFromList(List.of());
				companion.inventory().addItem(new ItemStack(Items.COOKED_BEEF, 2));
				companion.navigationService().clear();
				companion.teleportTo(cx + 4.5, surfY + 0.1, cz + 0.5);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null
						&& companion.brain().memory().latestOfType(MemoryEventType.CARED_FOR_OWNER).isPresent();
			}, 160);

			// 2. SocialGreetingImpulse: real client Shift-Shift tap -> double-crouch reply + GREETED_OWNER + trust growth
			float[] trustBeforeGreet = new float[1];
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				player.setHealth(player.getMaxHealth());
				companion.teleportTo(player.getX() + 2.5, player.getY(), player.getZ());
				trustBeforeGreet[0] = companion.mindState().snapshot().trust();
			});
			context.waitTicks(4);
			context.runOnClient(mc -> mc.options.keyShift.setDown(true));
			context.waitTicks(4);
			context.runOnClient(mc -> mc.options.keyShift.setDown(false));
			context.waitTicks(4);
			context.runOnClient(mc -> mc.options.keyShift.setDown(true));
			context.waitTicks(4);
			context.runOnClient(mc -> mc.options.keyShift.setDown(false));

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null
						&& companion.brain().memory().latestOfType(MemoryEventType.GREETED_OWNER).isPresent();
			}, 100);

			// 3. ShelterImpulse: rain starts with roof overhang nearby -> companion steps under shelter autonomously
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(companion.mindState().snapshot().trust() > trustBeforeGreet[0],
						"Expected Shift-Shift greeting to increase companion trust");

				int rx = player.getBlockX() + 4;
				int rz = player.getBlockZ();
				int surfY = player.getBlockY();
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						level.setBlockAndUpdate(new BlockPos(rx + dx, surfY + 3, rz + dz), Blocks.OAK_PLANKS.defaultBlockState());
					}
				}
				companion.teleportTo(player.getX() + 1.0, surfY + 0.1, player.getZ());
				var weather = level.getWeatherData();
				weather.setClearWeatherTime(0);
				weather.setRainTime(600);
				weather.setRaining(true);
				level.setRainLevel(1.0f);
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null
						&& companion.brain().memory().latestOfType(MemoryEventType.SHELTERED_FROM_RAIN).isPresent();
			}, 160);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				var weather = player.level().getWeatherData();
				weather.setRaining(false);
				weather.setClearWeatherTime(600);
				player.level().setRainLevel(0.0f);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(companion.brain().situation().updatedGameTime() >= 0L,
						"SituationSensor must populate WorldSituation");
				assertTrue(companion.brain().memory().size() > 0,
						"EpisodicMemory must record completed tasks/events");
				trustBeforeReload[0] = companion.mindState().snapshot().trust();
				assertTrue(trustBeforeReload[0] > 25.0f,
						"MindState trust should grow after completed orders and interactions, got " + trustBeforeReload[0]);
				SoulMateMod.LOGGER.info("[BrainV2GameTest] Live Brain v2 (Care + Shift-Greet + RainShelter) verified: {}",
						companion.brain().describeStateForDialogue());

				// === BRAIN V2.1 & V2.2 LIVE CHECKS: Hunger + EatWhenHungry, AutoArmor+Shield, SpatialMemory, Stance, Mini-GOAP ===
				// 1. Hunger + EatWhenHungryImpulse + AutoArmorMechanic (+ OFFHAND Shield) + SpatialMemory home anchor
				companion.vitals().apply(new CompanionVitals(10, 0.0f, 0.0f));
				companion.inventory().addItem(new ItemStack(Items.COOKED_BEEF, 2));
				companion.inventory().addItem(new ItemStack(Items.DIAMOND_CHESTPLATE, 1));
				companion.inventory().addItem(new ItemStack(Items.SHIELD, 1));
				BlockPos benchPos = companion.blockPosition().offset(2, 0, 0);
				player.level().setBlockAndUpdate(benchPos, Blocks.CRAFTING_TABLE.defaultBlockState());
			});

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null
						&& companion.vitals().snapshot().foodLevel() >= 16
						&& companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE)
						&& companion.getOffhandItem().is(Items.SHIELD)
						&& companion.brain().spatialMemory().homeAnchor().isPresent();
			}, 120);

			// 2. CompanionStance.STAY refuses follow/teleport when player moves 35 blocks away, then FOLLOW catches up
			double[] stayCoords = new double[2];
			context.runOnClient(mc -> ClientPlayNetworking.send(new SetStanceC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, CompanionStance.STAY.serializedName())));

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null && companion.stance() == CompanionStance.STAY;
			}, 40);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				stayCoords[0] = companion.getX();
				stayCoords[1] = companion.getZ();
				// Move player 35 blocks away (well past the 28-block FOLLOW teleport threshold)
				player.teleportTo(companion.getX() + 35.0, player.getY(), companion.getZ());
			});

			context.waitTicks(45);

			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				double driftSq = Math.pow(companion.getX() - stayCoords[0], 2) + Math.pow(companion.getZ() - stayCoords[1], 2);
				assertTrue(driftSq <= 16.0, "Companion in STAY stance must NOT follow or teleport away, driftSq=" + driftSq);
				assertTrue(companion.distanceTo(player) >= 28.0, "Companion in STAY must stay far behind moved owner");
			});

			// Switch back to FOLLOW -> companion must resume moving/catching up toward player
			context.runOnClient(mc -> ClientPlayNetworking.send(new SetStanceC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION, CompanionStance.FOLLOW.serializedName())));

			singleplayer.getServer().waitFor(server -> {
				ServerPlayer player = firstPlayer(server);
				if (player == null) {
					return false;
				}
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElse(null);
				return companion != null
						&& companion.stance() == CompanionStance.FOLLOW
						&& companion.distanceTo(player) < 25.0;
			}, 100);

			// 3. Brain v2.2 Mini-GOAP: remove all pickaxes from companion, place IRON_PICKAXE in a base chest + IRON_ORE nearby
			BlockPos[] goapOrePos = new BlockPos[1];
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				for (int i = 0; i < com.soulmate.core.component.InventoryComponent.SIZE; i++) {
					ItemStack s = companion.inventory().getSlot(i);
					if (!s.isEmpty() && s.isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState())) {
						companion.inventory().setSlot(i, ItemStack.EMPTY);
					}
				}
				BlockPos chestPos = companion.blockPosition().offset(2, 0, 1);
				level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
				if (level.getBlockEntity(chestPos) instanceof Container chest) {
					chest.setItem(0, new ItemStack(Items.IRON_PICKAXE));
					chest.setChanged();
				}
				companion.brain().spatialMemory().rememberAnchor(
						PointOfInterest.Kind.CHEST,
						new BlockPos3i(chestPos.getX(), chestPos.getY(), chestPos.getZ()),
						level.getGameTime());
				goapOrePos[0] = companion.blockPosition().offset(0, 0, 3);
				level.setBlockAndUpdate(goapOrePos[0], Blocks.IRON_ORE.defaultBlockState());
			});

			context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
					SoulMateNetworking.PROTOCOL_VERSION,
					MineBlocksTask.ID,
					Map.of("target", "minecraft:iron_ore", "count", "1"))));

			waitForTaskStartedAndCompleted(singleplayer, MineBlocksTask.ID, 240);

			// Verify Mini-GOAP mined iron_ore using chest pickaxe, then verify /companion stance assist & snapshot for reload
			singleplayer.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				CompanionEntity companion = WorldCompanionManager.get(server)
						.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(player.level().getBlockState(goapOrePos[0]).isAir(),
						"Mini-GOAP must borrow IRON_PICKAXE from base chest and mine IRON_ORE");
				executeCommand(server, player, "companion stance assist");
				assertTrue(companion.stance() == CompanionStance.ASSIST, "Expected ASSIST stance via command");
				assertTrue(companion.expressionState() != null, "ExpressionState must be synced");
				trustBeforeReload[0] = companion.mindState().snapshot().trust();
				foodBeforeReload[0] = companion.vitals().snapshot().foodLevel();
				SoulMateMod.LOGGER.info("[BrainV2_2GameTest] Live Hunger+AutoArmor+Shield+SpatialMemory+Stance+MiniGOAP verified: {}",
						companion.brain().describeStateForDialogue());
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
				assertTrue(Math.abs(companion.mindState().snapshot().trust() - trustBeforeReload[0]) < 0.01f,
						"MindState trust must persist across world reload: expected="
								+ trustBeforeReload[0] + ", got=" + companion.mindState().snapshot().trust());
				assertTrue(companion.vitals().snapshot().foodLevel() == foodBeforeReload[0],
						"Vitals foodLevel must persist across world reload: expected="
								+ foodBeforeReload[0] + ", got=" + companion.vitals().snapshot().foodLevel());
				assertTrue(companion.stance() == CompanionStance.ASSIST,
						"CompanionStance ASSIST must persist across world reload, got " + companion.stance());
				assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE),
						"Auto-equipped diamond chestplate must persist across world reload");
				assertTrue(companion.getOffhandItem().is(Items.SHIELD),
						"Auto-equipped offhand shield must persist across world reload");

				SoulMateMod.LOGGER.info(
						"[Stage3GameTest] Full Stage 1-3 + Brain v2.2 reload persistence verified: uuid={}, name='{}', trust={}, food={}/20, stance={}, shield={}, count={}",
						companion.getUUID(), companion.profile().name(),
						companion.mindState().snapshot().trust(),
						companion.vitals().snapshot().foodLevel(),
						companion.stance(),
						companion.getOffhandItem().is(Items.SHIELD),
						allCompanions.size());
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

	private static void waitForRequestCompleted(TestSingleplayerContext singleplayer, int timeoutTicks) {
		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.requestQueue().activeRequest().isPresent();
		}, 60);

		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.requestQueue().activeRequest().isEmpty();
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
