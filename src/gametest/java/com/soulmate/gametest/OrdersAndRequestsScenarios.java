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

import static com.soulmate.gametest.GameTestSupport.*;

/**
 * Modular GameTest scenarios for Stage 3 Orders (ChopWood, FindFood, MineBlocks, Cancel)
 * and Stage 4 Requests (AskForItem, AskForHelp, AskToGather, Inventory GUI).
 */
final class OrdersAndRequestsScenarios {
	private OrdersAndRequestsScenarios() {
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext singleplayer) {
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
	}
}
