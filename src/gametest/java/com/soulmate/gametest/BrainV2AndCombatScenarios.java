package com.soulmate.gametest;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.ChestCategory;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.LongTermStats;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.network.IssueTaskC2SPayload;
import com.soulmate.network.SetStanceC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.soulmate.gametest.GameTestSupport.*;

/**
 * Modular GameTest scenarios for Brain v2 / v2.1 / v2.2 / v2.3:
 * CareForOwner, Shift-Shift SocialGreeting, ShelterFromRain, Hunger + AutoArmor + Shield,
 * CompanionStance (STAY/FOLLOW/ASSIST), physically honest Mini-GOAP chest walk, and Live 3D Combat (Zombie + Creeper).
 */
final class BrainV2AndCombatScenarios {
	record ReloadSnapshot(
			float trust,
			int foodLevel,
			BlockPos3i chestAnchor,
			PersonalityProfile personality,
			LongTermStats longTermStats) {
	}

	private BrainV2AndCombatScenarios() {
	}

	static ReloadSnapshot run(ClientGameTestContext context, TestSingleplayerContext singleplayer) {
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

		// === BRAIN V2 LIVE TESTS: CareForOwner + SocialGreeting (Shift-Shift) + ShelterFromRain ===
		// 1. CareForOwnerImpulse: injured owner receives food proactively from companion's bag
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			int cx = player.getBlockX();
			int cz = player.getBlockZ();
			int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
			for (int dx = -8; dx <= 8; dx++) {
				for (int dz = -8; dz <= 8; dz++) {
					level.setBlockAndUpdate(new BlockPos(cx + dx, surfY - 1, cz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
					for (int dy = 0; dy <= 5; dy++) {
						level.setBlockAndUpdate(new BlockPos(cx + dx, surfY + dy, cz + dz), Blocks.AIR.defaultBlockState());
					}
				}
			}
			player.teleportTo(cx + 0.5, surfY + 0.1, cz + 0.5);
			player.setHealth(8.0f);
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
			companion.brain().samplerCache().clear();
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
			assertTrue(companion.mindState().snapshot().trust() > 25.0f,
					"MindState trust should grow after completed orders and interactions");
			SoulMateMod.LOGGER.info("[BrainV2GameTest] Live Brain v2 (Care + Shift-Greet + RainShelter) verified: {}",
					companion.brain().describeStateForDialogue());

			// === BRAIN V2.1 & V2.2 LIVE CHECKS: Hunger + EatWhenHungry, AutoArmor+Shield, SpatialMemory ===
			companion.vitals().apply(new CompanionVitals(10, 0.0f, 0.0f));
			companion.inventory().addItem(new ItemStack(Items.COOKED_BEEF, 2));
			companion.inventory().addItem(new ItemStack(Items.DIAMOND_CHESTPLATE, 1));
			companion.inventory().addItem(new ItemStack(Items.SHIELD, 1));
			BlockPos benchPos = companion.blockPosition().offset(2, 0, 0);
			player.level().setBlockAndUpdate(benchPos, Blocks.CRAFTING_TABLE.defaultBlockState());
			companion.brain().samplerCache().clear();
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

		// === STANCE CHECK: STAY refuses follow/teleport at 35 blocks, FOLLOW resumes catch-up ===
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

		// === BRAIN V2.3 PHYSICALLY HONEST MINI-GOAP: chest is 6 blocks away (outside reach!) -> walk -> open -> mine ===
		BlockPos[] goapPositions = new BlockPos[2]; // [0] = orePos, [1] = chestPos
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			int cx = player.getBlockX();
			int cz = player.getBlockZ();
			int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
			for (int dx = -8; dx <= 8; dx++) {
				for (int dz = -8; dz <= 8; dz++) {
					level.setBlockAndUpdate(new BlockPos(cx + dx, surfY - 1, cz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
					for (int dy = 0; dy <= 4; dy++) {
						level.setBlockAndUpdate(new BlockPos(cx + dx, surfY + dy, cz + dz), Blocks.AIR.defaultBlockState());
					}
				}
			}
			player.teleportTo(cx + 0.5, surfY + 0.1, cz - 2.5);
			companion.navigationService().clear();
			companion.teleportTo(cx + 0.5, surfY + 0.1, cz + 0.5);
			companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			for (int i = 0; i < InventoryComponent.SIZE; i++) {
				ItemStack s = companion.inventory().getSlot(i);
				if (!s.isEmpty() && s.isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState())) {
					companion.inventory().setSlot(i, ItemStack.EMPTY);
				}
			}
			// Place base chest 6 blocks away (> 4.5 block physical reach so telekinesis is impossible!)
			BlockPos chestPos = new BlockPos(cx + 6, surfY, cz);
			level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
			if (level.getBlockEntity(chestPos) instanceof Container chest) {
				chest.setItem(0, new ItemStack(Items.IRON_PICKAXE));
				chest.setChanged();
			}
			companion.brain().spatialMemory().rememberAnchor(
					PointOfInterest.Kind.CHEST,
					new BlockPos3i(chestPos.getX(), chestPos.getY(), chestPos.getZ()),
					level.getGameTime());
			BlockPos orePos = new BlockPos(cx - 2, surfY, cz + 2);
			level.setBlockAndUpdate(orePos, Blocks.IRON_ORE.defaultBlockState());
			goapPositions[0] = orePos;
			goapPositions[1] = chestPos;
		});

		context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
				SoulMateNetworking.PROTOCOL_VERSION,
				MineBlocksTask.ID,
				Map.of("target", "minecraft:iron_ore", "count", "1"))));

		waitForTaskStartedAndCompleted(singleplayer, MineBlocksTask.ID, 320);

		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			assertTrue(player.level().getBlockState(goapPositions[0]).isAir(),
					"Physical Mini-GOAP must walk to 6-block chest, borrow IRON_PICKAXE, and mine IRON_ORE");
			SoulMateMod.LOGGER.info("[BrainV2_3GameTest] Physical Mini-GOAP chest walk & iron_ore harvest verified");
		});

		// === NEW LIVE 3D COMBAT SCENARIO: Real Zombie melee kill + Bow Ranged Shot + Swelling Creeper shield-retreat ===
		runLiveCombatScenario(context, singleplayer);

		// === NEW LIVE BASE & TRANSPORT ROUTINES: Auto-Unload Full Backpack to Base Chest + Coop Boat Boarding ===
		runBaseDepositAndBoatScenario(context, singleplayer, goapPositions[1]);

		// === ACTIVE EXPLORATION LIVE SCENARIO: Distant oak tree 32 blocks away (outside 14-block local scan) ===
		runActiveExplorationScenario(context, singleplayer);

		// Finalize stance + custom personality & capture reload persistence snapshot
		PersonalityProfile customPersonality = new PersonalityProfile(1.25f, 1.30f, 0.85f, 1.10f, 1.15f);
		return singleplayer.getServer().computeOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			player.setHealth(player.getMaxHealth());
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			executeCommand(server, player, "companion stance assist");
			assertTrue(companion.stance() == CompanionStance.ASSIST, "Expected ASSIST stance via command");
			assertTrue(companion.expressionState() != null, "ExpressionState must be synced");
			companion.brain().setPersonality(customPersonality);
			BlockPos3i chestAnchor = new BlockPos3i(
					goapPositions[1].getX(), goapPositions[1].getY(), goapPositions[1].getZ());
			companion.brain().spatialMemory().rememberAnchor(
					PointOfInterest.Kind.CHEST, chestAnchor, player.level().getGameTime());
			companion.asView().mind().memories().get(WaypointMemory.TYPE)
					.rememberWaypoint("base_camp", chestAnchor, player.level().getGameTime());
			WorldCompanionManager.get(server).syncRuntimeState(companion, player.level());
			SoulMateMod.LOGGER.info("[BrainV2_3GameTest] Live Brain+Combat+Memory snapshot ready: {}",
					companion.brain().describeStateForDialogue());
			return new ReloadSnapshot(
					companion.mindState().snapshot().trust(),
					companion.vitals().snapshot().foodLevel(),
					chestAnchor,
					customPersonality,
					companion.brain().longTermMemory().stats());
		});
	}

	private static void runLiveCombatScenario(ClientGameTestContext context, TestSingleplayerContext singleplayer) {
		// Part A: Spawn a helmeted Zombie (sunburn-proof) near the owner -> companion engages via 3D A* & defeats it!
		Zombie[] testZombie = new Zombie[1];
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			player.setHealth(player.getMaxHealth());
			companion.setHealth(companion.getMaxHealth());
			companion.inventory().addItem(new ItemStack(Items.IRON_SWORD, 1));
			companion.navigationService().clear();
			companion.teleportTo(player.getX() + 1.5, player.getY(), player.getZ());

			Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
			assertTrue(zombie != null, "Failed to spawn test Zombie");
			zombie.setPos(player.getX() + 5.0, player.getY(), player.getZ());
			zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
			zombie.setHealth(8.0f); // Fast decisive combat verification
			zombie.setTarget(player);
			level.addFreshEntity(zombie);
			testZombie[0] = zombie;
		});

		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null
					&& testZombie[0] != null
					&& !testZombie[0].isAlive()
					&& companion.brain().memory().latestOfType(MemoryEventType.PROTECTED_OWNER).isPresent();
		}, 180);

		SoulMateMod.LOGGER.info("[CombatGameTest] Live 3D A* Zombie engagement & kill verified");

		// Part B: Spawn a swelling Creeper right near owner -> companion raises offhand shield, retreats safely & survives!
		Creeper[] testCreeper = new Creeper[1];
		boolean[] observedShieldRetreat = new boolean[1];
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			player.setHealth(player.getMaxHealth());
			companion.setHealth(companion.getMaxHealth());
			companion.navigationService().clear();
			companion.teleportTo(player.getX() + 2.0, player.getY(), player.getZ());

			Creeper creeper = EntityTypes.CREEPER.create(level, EntitySpawnReason.COMMAND);
			assertTrue(creeper != null, "Failed to spawn test Creeper");
			creeper.setPos(player.getX() + 4.0, player.getY(), player.getZ());
			creeper.setTarget(player);
			creeper.ignite();
			level.addFreshEntity(creeper);
			testCreeper[0] = creeper;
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
			if ("creeper_shield_retreat".equals(companion.navigationService().lastTacticalNote())
					|| companion.isUsingItem()) {
				observedShieldRetreat[0] = true;
			}
			return testCreeper[0] != null && !testCreeper[0].isAlive();
		}, 100);

		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			assertTrue(observedShieldRetreat[0],
					"Companion must trigger creeper_shield_retreat with offhand shield against swelling Creeper");
			assertTrue(companion.isAlive() && companion.getHealth() > 0.0f,
					"Companion must survive swelling Creeper blast via shield + 3D A* safe retreat, hp=" + companion.getHealth());
			SoulMateMod.LOGGER.info(
					"[CombatGameTest] Live Creeper shield-retreat & survival verified: hp={}/{}, note={}",
					companion.getHealth(), companion.getMaxHealth(),
					companion.navigationService().lastTacticalNote());
		});

		// Part C: Live Bow Ranged Combat (companion carries BOW + ARROWs and shoots a mid-range Zombie!)
		Zombie[] rangedZombie = new Zombie[1];
		boolean[] observedBowShot = new boolean[1];
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			int px = player.getBlockX();
			int pz = player.getBlockZ();
			int surfY = player.getBlockY();
			for (int dx = -6; dx <= 7; dx++) {
				for (int dz = -4; dz <= 4; dz++) {
					level.setBlockAndUpdate(new BlockPos(px + dx, surfY - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState());
					for (int dy = 0; dy <= 3; dy++) {
						level.setBlockAndUpdate(new BlockPos(px + dx, surfY + dy, pz + dz), Blocks.AIR.defaultBlockState());
					}
				}
			}
			player.setHealth(player.getMaxHealth());
			companion.setHealth(companion.getMaxHealth());
			companion.inventory().addItem(new ItemStack(Items.BOW, 1));
			companion.inventory().addItem(new ItemStack(Items.ARROW, 12));
			companion.navigationService().clear();
			companion.teleportTo(px - 4.0 + 0.5, surfY + 0.1, pz + 0.5);

			Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
			assertTrue(zombie != null, "Failed to spawn ranged test Zombie");
			zombie.setPos(px + 5.0 + 0.5, surfY + 0.1, pz + 0.5);
			zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
			zombie.setNoAi(true);
			zombie.setTarget(player);
			level.addFreshEntity(zombie);
			rangedZombie[0] = zombie;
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
			if ("ranged_bow_shot".equals(companion.navigationService().lastTacticalNote())) {
				observedBowShot[0] = true;
			}
			return observedBowShot[0] && rangedZombie[0] != null && rangedZombie[0].getHealth() < rangedZombie[0].getMaxHealth();
		}, 140);

		singleplayer.getServer().runOnServer(server -> {
			if (rangedZombie[0] != null && rangedZombie[0].isAlive()) {
				rangedZombie[0].discard();
			}
			SoulMateMod.LOGGER.info("[CombatGameTest] Live Bow ranged kiting & arrow hit verified");
		});

		// Part D: Live Bow Hunting of Passive Mob during FindFoodTask when companion has NO melee weapon!
		Pig[] huntPig = new Pig[1];
		boolean[] observedBowHunt = new boolean[1];
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			int px = player.getBlockX();
			int pz = player.getBlockZ();
			int surfY = player.getBlockY();
			// Strip all melee weapons so companion ONLY has Bow + Arrows (keep owner in line of fire to verify friendly-fire sidestep!)
			player.setHealth(player.getMaxHealth());
			companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			companion.inventory().loadFromList(List.of());
			companion.inventory().addItem(new ItemStack(Items.BOW, 1));
			companion.inventory().addItem(new ItemStack(Items.ARROW, 12));
			companion.navigationService().clear();
			companion.teleportTo(px - 3.0 + 0.5, surfY + 0.1, pz + 0.5);

			Pig pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
			assertTrue(pig != null, "Failed to spawn test Pig for bow hunting");
			pig.setPos(px + 5.0 + 0.5, surfY + 0.1, pz + 0.5);
			pig.setHealth(4.0f);
			pig.setNoAi(true);
			level.addFreshEntity(pig);
			huntPig[0] = pig;
		});

		context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
				SoulMateNetworking.PROTOCOL_VERSION,
				FindFoodTask.ID,
				Map.of("count", "1"))));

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
			if ("ranged_hunt_shot".equals(companion.navigationService().lastTacticalNote())) {
				observedBowHunt[0] = true;
			}
			return observedBowHunt[0] && huntPig[0] != null && !huntPig[0].isAlive();
		}, 180);

		// Cancel FindFood cleanly once bow hunt kill is verified so subsequent scenarios start clean
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			companion.cancelOrders(player);
			companion.navigationService().clear();
			assertTrue(player.isAlive() && player.getHealth() >= player.getMaxHealth(),
					"Friendly-fire check failed: owner must NOT be hit by companion's bow! hp=" + player.getHealth());
			assertTrue(observedBowHunt[0], "Companion without melee weapon must hunt wild pig using Bow (ranged_hunt_shot)");
			SoulMateMod.LOGGER.info("[CombatGameTest] Live Bow-only FindFood hunting + friendly-fire sidestep verified (ownerHp={}/{})",
					player.getHealth(), player.getMaxHealth());
		});
	}

	private static void runBaseDepositAndBoatScenario(
			ClientGameTestContext context, TestSingleplayerContext singleplayer, BlockPos baseChestPos) {
		// 1. Auto-unload full backpack (>= 21 occupied slots) to matching thematic WOOD chest (ignoring closer ORES chest!)
		//    while preserving gear, food reserve, AND a custom-named personal gift stick!
		BlockPos oresChestPos = baseChestPos.offset(-2, 0, 2);
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			player.setHealth(player.getMaxHealth());
			companion.navigationService().clear();
			companion.teleportTo(baseChestPos.getX() - 4.5, baseChestPos.getY() + 0.1, baseChestPos.getZ() + 0.5);
			player.teleportTo(baseChestPos.getX() - 4.5, baseChestPos.getY() + 0.1, baseChestPos.getZ() - 2.5);
			level.setBlockAndUpdate(baseChestPos, Blocks.CHEST.defaultBlockState());
			if (level.getBlockEntity(baseChestPos) instanceof Container woodChest) {
				woodChest.setItem(0, new ItemStack(Items.OAK_LOG, 2));
				woodChest.setChanged();
			}
			level.setBlockAndUpdate(oresChestPos, Blocks.CHEST.defaultBlockState());
			if (level.getBlockEntity(oresChestPos) instanceof Container oresChest) {
				oresChest.setItem(0, new ItemStack(Items.IRON_INGOT, 4));
				oresChest.setChanged();
			}
			companion.brain().spatialMemory().rememberChest(
					new BlockPos3i(oresChestPos.getX(), oresChestPos.getY(), oresChestPos.getZ()),
					Set.of(ChestCategory.ORES),
					level.getGameTime());
			companion.brain().spatialMemory().rememberChest(
					new BlockPos3i(baseChestPos.getX(), baseChestPos.getY(), baseChestPos.getZ()),
					Set.of(ChestCategory.WOOD),
					level.getGameTime());

			// Fill 23 slots with surplus sticks + keep food reserve (6 beef -> must keep >= 4!) + 1 named personal gift stick!
			companion.inventory().loadFromList(List.of());
			companion.inventory().setSlot(0, new ItemStack(Items.COOKED_BEEF, 6));
			companion.inventory().setSlot(1, new ItemStack(Items.IRON_SWORD, 1));
			ItemStack namedGift = new ItemStack(Items.STICK, 1);
			namedGift.set(DataComponents.CUSTOM_NAME, Component.literal("Lucky Stick"));
			companion.inventory().setSlot(2, namedGift);
			for (int slot = 3; slot < 24; slot++) {
				companion.inventory().setSlot(slot, new ItemStack(Items.STICK, 8));
			}
		});

		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && companion.inventory().occupiedSlotCount() < 10;
		}, 180);

		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			int woodChestSticks = 0;
			if (level.getBlockEntity(baseChestPos) instanceof Container chest) {
				for (int i = 0; i < chest.getContainerSize(); i++) {
					if (chest.getItem(i).is(Items.STICK)) {
						woodChestSticks += chest.getItem(i).getCount();
					}
				}
			}
			int oresChestSticks = 0;
			if (level.getBlockEntity(oresChestPos) instanceof Container chest) {
				for (int i = 0; i < chest.getContainerSize(); i++) {
					if (chest.getItem(i).is(Items.STICK)) {
						oresChestSticks += chest.getItem(i).getCount();
					}
				}
			}
			boolean keptNamedGift = false;
			for (int i = 0; i < InventoryComponent.SIZE; i++) {
				ItemStack s = companion.inventory().getSlot(i);
				if (!s.isEmpty() && s.has(DataComponents.CUSTOM_NAME)) {
					keptNamedGift = true;
					break;
				}
			}
			int keptBeef = companion.inventory().snapshotItemCounts().getOrDefault("minecraft:cooked_beef", 0);
			assertTrue(woodChestSticks >= 100,
					"Expected surplus sticks sorted into themed WOOD chest, got " + woodChestSticks);
			assertTrue(oresChestSticks == 0,
					"Closer ORES chest must NOT receive wood sticks when WOOD chest is known, got " + oresChestSticks);
			assertTrue(keptNamedGift, "Custom-named personal gift must NEVER be unloaded into a chest");
			assertTrue(keptBeef >= InventoryComponent.RESERVE_EDIBLE_ITEMS,
					"Companion must preserve edible reserve (>= 4), kept " + keptBeef);
			SoulMateMod.LOGGER.info(
					"[BaseRoutineGameTest] Memory v2 thematic WOOD chest sort + gift protection verified: woodSticks={}, oresSticks={}, keptGift={}, keptBeef={}",
					woodChestSticks, oresChestSticks, keptNamedGift, keptBeef);
		});

		// 2. Cooperative Boat boarding & auto-dismount
		Boat[] testBoat = new Boat[1];
		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();
			Boat boat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
			assertTrue(boat != null, "Failed to spawn test Oak Boat");
			boat.setPos(player.getX() + 2.0, player.getY(), player.getZ());
			level.addFreshEntity(boat);
			player.startRiding(boat);
			companion.navigationService().clear();
			companion.teleportTo(boat.getX() - 2.5, boat.getY(), boat.getZ());
			testBoat[0] = boat;
		});

		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && testBoat[0] != null && companion.getVehicle() == testBoat[0];
		}, 120);

		// Owner dismounts -> companion must automatically dismount too!
		singleplayer.getServer().runOnServer(server -> firstPlayer(server).stopRiding());

		singleplayer.getServer().waitFor(server -> {
			ServerPlayer player = firstPlayer(server);
			if (player == null) {
				return false;
			}
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElse(null);
			return companion != null && !companion.isPassenger();
		}, 60);

		singleplayer.getServer().runOnServer(server -> {
			if (testBoat[0] != null && testBoat[0].isAlive()) {
				testBoat[0].discard();
			}
			SoulMateMod.LOGGER.info("[VehicleGameTest] Cooperative Boat boarding & auto-dismount verified");
		});
	}

	private static void runActiveExplorationScenario(
			ClientGameTestContext context, TestSingleplayerContext singleplayer) {
		BlockPos[] treeBase = new BlockPos[1];
		int[] ownerLogsBefore = new int[1];
		boolean[] observedExploring = new boolean[1];

		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			CompanionEntity companion = WorldCompanionManager.get(server)
					.findLoadedCompanion(server, player.getUUID()).orElseThrow();

			int cx = player.getBlockX();
			int cz = player.getBlockZ();
			int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);

			// Clear any stray logs within local scan radius (18 blocks) and keep a clean path east to dx=+32
			for (int dx = -18; dx <= 36; dx++) {
				for (int dz = -18; dz <= 18; dz++) {
					if (dx >= -18 && dx <= 18) {
						for (int dy = 0; dy <= 7; dy++) {
							BlockPos p = new BlockPos(cx + dx, surfY + dy, cz + dz);
							if (level.getBlockState(p).is(Blocks.OAK_LOG) || level.getBlockState(p).is(Blocks.OAK_LEAVES)) {
								level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
							}
						}
					}
				}
			}
			for (int dx = -2; dx <= 36; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					level.setBlock(new BlockPos(cx + dx, surfY - 1, cz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
					for (int dy = 0; dy <= 5; dy++) {
						level.setBlock(new BlockPos(cx + dx, surfY + dy, cz + dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					}
				}
			}

			// Place a natural Oak Tree 32 blocks east — completely outside ChopWoodTask's 14-block local scan!
			BlockPos base = new BlockPos(cx + 32, surfY, cz);
			treeBase[0] = base;
			for (int y = 0; y < 3; y++) {
				level.setBlock(base.above(y), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
			}
			var naturalLeaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					level.setBlock(base.offset(dx, 3, dz), naturalLeaves, Block.UPDATE_ALL);
				}
			}
			level.setBlock(base.above(4), naturalLeaves, Block.UPDATE_ALL);

			player.setHealth(player.getMaxHealth());
			player.teleportTo(cx + 0.5, surfY + 0.1, cz + 0.5);
			ownerLogsBefore[0] = player.getInventory().countItem(Items.OAK_LOG);

			companion.setHealth(companion.getMaxHealth());
			companion.inventory().loadFromList(List.of());
			companion.inventory().addItem(new ItemStack(Items.IRON_AXE, 1));
			companion.navigationService().clear();
			companion.teleportTo(cx + 1.5, surfY + 0.1, cz + 0.5);
		});

		context.runOnClient(mc -> ClientPlayNetworking.send(new IssueTaskC2SPayload(
				SoulMateNetworking.PROTOCOL_VERSION,
				ChopWoodTask.ID,
				Map.of("count", "3"))));

		// Observe active exploration kick in and run all the way through distant tree discovery, chopping, and delivery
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
			if ("exploring_area".equals(companion.navigationService().lastTacticalNote())) {
				observedExploring[0] = true;
			}
			return observedExploring[0] && companion.taskQueue().activeTask().isEmpty();
		}, 600);

		singleplayer.getServer().runOnServer(server -> {
			ServerPlayer player = firstPlayer(server);
			ServerLevel level = player.level();
			int ownerLogsAfter = player.getInventory().countItem(Items.OAK_LOG);
			assertTrue(observedExploring[0],
					"Companion must enter active exploration (exploring_area) when no tree exists within local 14-block scan");
			assertTrue(level.getBlockState(treeBase[0]).isAir(),
					"Companion must discover & chop the distant Oak Tree at 32 blocks away");
			assertTrue(ownerLogsAfter > ownerLogsBefore[0],
					"Companion must return and deliver distant oak logs to owner: before="
							+ ownerLogsBefore[0] + ", after=" + ownerLogsAfter);
			SoulMateMod.LOGGER.info(
					"[ExploreGameTest] Active exploration (32b distant tree discovery, harvest & delivery) verified: gainedLogs={}",
					ownerLogsAfter - ownerLogsBefore[0]);
		});
	}
}
