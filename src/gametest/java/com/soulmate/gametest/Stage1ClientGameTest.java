package com.soulmate.gametest;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.appearance.SkinRef;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.client.screen.OnboardingScreen;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.pathing.MinecraftTerrainView;
import com.soulmate.core.skin.ServerSkinStorage;
import com.soulmate.core.skin.SkinValidator;
import com.soulmate.core.state.CompanionRecord;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.core.world.WorldPermissionService;
import com.soulmate.network.SaveProfileC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.UploadSkinC2SPayload;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.List;
import java.util.UUID;

import static com.soulmate.gametest.GameTestSupport.*;

/**
 * Slim Fabric ClientGameTest orchestrator delegating to modular scenario suites:
 * <ul>
 *   <li>Stage 1 &amp; 2: Onboarding, slim custom skin, custom voice pack, commands</li>
 *   <li>{@link OrdersAndRequestsScenarios}: Stage 3 Orders + Stage 4 Requests + Inventory GUI</li>
 *   <li>{@link NavigationAndSwimmingScenarios}: 3D A* obstacle courses + Tactical + Reflexes + River Swimming</li>
 *   <li>{@link BrainV2AndCombatScenarios}: Brain v2–v2.3 (Care, Shift-Greet, RainShelter, Hunger, AutoArmor+Shield, Stance, Physical Mini-GOAP, Live 3D Combat)</li>
 *   <li>Full World Reload Persistence: Profile, MindState, Vitals, Stance, Equipment, SpatialMemory, PersonalityProfile</li>
 * </ul>
 */
public final class Stage1ClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		UUID spawnedCompanionUuid;
		BrainV2AndCombatScenarios.ReloadSnapshot reloadSnapshot;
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

			// === MODULAR SCENARIO SUITES ===
			OrdersAndRequestsScenarios.run(context, singleplayer);
			NavigationAndSwimmingScenarios.run(context, singleplayer);
			reloadSnapshot = BrainV2AndCombatScenarios.run(context, singleplayer);
		}

		// === WORLD RELOAD PERSISTENCE CHECK (incl. SpatialMemory & PersonalityProfile!) ===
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
				assertTrue(companion.taskQueue().activeTask().isEmpty(), "Completed task queue stays clean on reload");
				assertTrue(Math.abs(companion.mindState().snapshot().trust() - reloadSnapshot.trust()) < 0.01f,
						"MindState trust must persist across world reload: expected="
								+ reloadSnapshot.trust() + ", got=" + companion.mindState().snapshot().trust());
				assertTrue(companion.vitals().snapshot().foodLevel() == reloadSnapshot.foodLevel(),
						"Vitals foodLevel must persist across world reload: expected="
								+ reloadSnapshot.foodLevel() + ", got=" + companion.vitals().snapshot().foodLevel());
				assertTrue(companion.stance() == CompanionStance.ASSIST,
						"CompanionStance ASSIST must persist across world reload, got " + companion.stance());
				assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE),
						"Auto-equipped diamond chestplate must persist across world reload");
				assertTrue(companion.getOffhandItem().is(Items.SHIELD),
						"Auto-equipped offhand shield must persist across world reload");
				assertTrue(companion.brain().personality().equals(reloadSnapshot.personality()),
						"PersonalityProfile must persist across world reload: expected="
								+ reloadSnapshot.personality() + ", got=" + companion.brain().personality());
				assertTrue(companion.brain().spatialMemory().rememberedChests().stream()
								.anyMatch(c -> reloadSnapshot.chestAnchor().equals(c.pos())),
						"SpatialMemory base WOOD chest must persist in multi-chest catalog across world reload: expected="
								+ reloadSnapshot.chestAnchor() + ", got="
								+ companion.brain().spatialMemory().rememberedChests());
				assertTrue(companion.brain().spatialMemory().rememberedChests().size() >= 2,
						"Memory v2 multi-chest catalog must persist across world reload, got "
								+ companion.brain().spatialMemory().rememberedChests().size());
				var restoredStats = companion.brain().longTermMemory().stats();
				assertTrue(restoredStats.equals(reloadSnapshot.longTermStats()),
						"Memory v2 LongTermStats must persist across world reload: expected="
								+ reloadSnapshot.longTermStats() + ", got=" + restoredStats);
				assertTrue(restoredStats.tasksCompleted() >= 1
								&& restoredStats.blocksMinedTogether() >= 1
								&& restoredStats.mobsKilledTogether() >= 1
								&& restoredStats.explorationsCompleted() >= 1,
						"Memory v2 LongTermStats must record real gameplay history: " + restoredStats);
				assertTrue(!companion.brain().longTermMemory().milestones().isEmpty(),
						"Memory v2 milestones must be recorded and persisted across world reload");
				var restoredBaseWp = companion.asView().mind().memories().get(WaypointMemory.TYPE).getWaypoint("base_camp");
				assertTrue(restoredBaseWp.isPresent() && reloadSnapshot.chestAnchor().equals(restoredBaseWp.get().pos()),
						"Pluggable WaypointMemory module must persist across world reload: expected="
								+ reloadSnapshot.chestAnchor() + ", got=" + restoredBaseWp);

				SoulMateMod.LOGGER.info(
						"[Stage1ClientGameTest] Full modular suite + Brain v2.5 / Memory v2 reload persistence verified: uuid={}, name='{}', trust={}, food={}/20, stance={}, chests={}, longTerm={{{}}}",
						companion.getUUID(), companion.profile().name(),
						companion.mindState().snapshot().trust(),
						companion.vitals().snapshot().foodLevel(),
						companion.stance(),
						companion.brain().spatialMemory().rememberedChests().size(),
						companion.brain().longTermMemory().compactSummary(4));

				// === P0-4: Anti-griefing (planks/glass never breakable by pathing; mobGriefing=false blocks breaking) ===
				ServerLevel level = player.level();
				BlockPos testPlanks = companion.blockPosition().offset(2, 0, 0);
				BlockPos testGlass = companion.blockPosition().offset(2, 0, 1);
				BlockPos testDirt = companion.blockPosition().offset(2, 0, 2);
				level.setBlock(testPlanks, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(testGlass, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(testDirt, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
				MinecraftTerrainView terrainView = new MinecraftTerrainView(companion, level);
				assertTrue(Double.isInfinite(terrainView.breakCostAt(testPlanks.getX(), testPlanks.getY(), testPlanks.getZ())),
						"P0-4: Pathing must NEVER break OAK_PLANKS");
				assertTrue(Double.isInfinite(terrainView.breakCostAt(testGlass.getX(), testGlass.getY(), testGlass.getZ())),
						"P0-4: Pathing must NEVER break GLASS");
				level.getGameRules().set(GameRules.MOB_GRIEFING, false, server);
				try {
					assertTrue(!WorldPermissionService.canBreakBlock(companion, level, testDirt, Blocks.DIRT.defaultBlockState()),
							"P0-4: mobGriefing=false must block companion block breaking");
				} finally {
					level.getGameRules().set(GameRules.MOB_GRIEFING, true, server);
				}

				// === P0-1: Backpack + 6 equipment slots survive death and respawn ===
				companion.inventory().addItem(new ItemStack(Items.DIAMOND, 3));
				companion.kill(level);
				// === P1-1: recallCompanion must respect respawn cooldown ===
				assertTrue(manager.recallCompanion(player) == null,
						"P1-1: recallCompanion must NOT bypass respawn cooldown");
			});

			context.waitTicks(WorldCompanionManager.RESPAWN_COOLDOWN_TICKS + 25);

			reopened.getServer().runOnServer(server -> {
				ServerPlayer player = firstPlayer(server);
				ServerLevel level = player.level();
				WorldCompanionManager manager = WorldCompanionManager.get(server);
				CompanionEntity respawned = manager.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				int diamonds = respawned.inventory().countMatchingItems("minecraft:diamond");
				assertTrue(diamonds >= 3, "P0-1: Companion backpack diamonds must survive death+respawn, got " + diamonds);
				assertTrue(respawned.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE),
						"P0-1: Equipped armor must survive death+respawn");
				assertTrue(respawned.getOffhandItem().is(Items.SHIELD),
						"P0-1: Equipped offhand shield must survive death+respawn");

				// === P1-6: Owner friendly-fire protection & synced owner check ===
				float hpBefore = respawned.getHealth();
				assertTrue(!respawned.hurtServer(level, level.damageSources().playerAttack(player), 6.0f),
						"P1-6: Owner direct attack must be blocked when ownerFriendlyFire=false");
				assertTrue(respawned.getHealth() == hpBefore, "P1-6: Companion HP must remain unchanged");
				assertTrue(respawned.isOwnedBy(player), "P1-6: isOwnedBy must match owner");

				// === P1-3: /companion dismiss preserves items & profile, /companion summon restores ===
				assertTrue(executeCommand(server, player, "companion dismiss") == 1, "P1-3: /companion dismiss failed");
				assertTrue(manager.getRecord(player.getUUID()).orElseThrow().isDismissed(),
						"P1-3: CompanionRecord must be STATE_DISMISSED");
				assertTrue(manager.findLoadedCompanion(server, player.getUUID()).isEmpty(),
						"P1-3: Dismissed companion must not remain loaded");
				assertTrue(executeCommand(server, player, "companion summon") == 1, "P1-3: /companion summon failed");
				CompanionEntity summoned = manager.findLoadedCompanion(server, player.getUUID()).orElseThrow();
				assertTrue(summoned.inventory().countMatchingItems("minecraft:diamond") >= 3,
						"P1-3: Summoned companion must keep backpack items");
				assertTrue(summoned.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE),
						"P1-3: Summoned companion must keep equipped armor");

				SoulMateMod.LOGGER.info(
						"[Stage1ClientGameTest] P0-1, P0-4, P1-1, P1-3, P1-6 verified cleanly: diamonds={}",
						summoned.inventory().countMatchingItems("minecraft:diamond"));
			});
		}
	}
}
