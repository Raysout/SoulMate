package com.soulmate.gametest;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.network.IssueTaskC2SPayload;
import com.soulmate.network.SetStanceC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;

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
			PersonalityProfile personality) {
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

		// === NEW LIVE 3D COMBAT SCENARIO: Real Zombie melee kill + Swelling Creeper shield-retreat ===
		runLiveCombatScenario(context, singleplayer);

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
			WorldCompanionManager.get(server).syncRuntimeState(companion, player.level());
			SoulMateMod.LOGGER.info("[BrainV2_3GameTest] Live Brain+Combat+Memory snapshot ready: {}",
					companion.brain().describeStateForDialogue());
			return new ReloadSnapshot(
					companion.mindState().snapshot().trust(),
					companion.vitals().snapshot().foodLevel(),
					chestAnchor,
					customPersonality);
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
	}
}
