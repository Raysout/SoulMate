package com.soulmate.core;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.PrioritySelectorNode;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.bt.leaf.FrontierExploreHelper;
import com.soulmate.ai.mind.EpisodicMemory;
import com.soulmate.ai.mind.LongTermMemory;
import com.soulmate.ai.mind.MemoryStore;
import com.soulmate.ai.mind.SpatialMemory;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.ai.mind.impulse.DepositToBaseChestImpulse;
import com.soulmate.ai.mind.impulse.RideVehicleWithOwnerImpulse;
import com.soulmate.ai.mind.impulse.SleepNearbyImpulse;
import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.CompanionSensor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.mind.ChestCategory;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.SpatialMemoryView;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.view.BagControl;
import com.soulmate.api.view.BodyControl;
import com.soulmate.api.view.MindControl;
import com.soulmate.api.view.WorldControl;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.component.BrainMemoryCodecs;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.feature.tasks.MineBlocksTask;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class Priority1And2UnitTest {
	@AfterEach
	void resetConfig() {
		SoulMateConfig.setForTesting(SoulMateConfig.DEFAULTS);
	}

	@Test
	void soulMateConfigRoundTripAndClamping(@TempDir Path tempDir) throws Exception {
		Path cfgFile = tempDir.resolve("soulmate.json");
		// 1. Auto-create defaults when missing
		SoulMateConfig initial = SoulMateConfig.loadOrCreate(cfgFile);
		assertEquals(SoulMateConfig.DEFAULTS, initial);
		assertTrue(Files.isRegularFile(cfgFile));

		// 2. Write custom values including out-of-range fields -> must clamp safely
		String customJson = """
				{
				  "astarMaxNodes": 1500,
				  "astarTimeBudgetNanos": 99999999,
				  "teleportFallbackDistance": 42.5,
				  "hungerEnabled": false,
				  "autoArmorEnabled": true,
				  "allowTerrainModification": false,
				  "shelterScanCacheTicks": 80,
				  "poiScanCacheTicks": 3,
				  "passivePickupIntervalTicks": 8,
				  "exploreSearchRadius": 250,
				  "maxExploreSeconds": 5
				}
				""";
		Files.writeString(cfgFile, customJson, StandardCharsets.UTF_8);

		SoulMateConfig loaded = SoulMateConfig.loadOrCreate(cfgFile);
		assertEquals(1500, loaded.astarMaxNodes());
		assertEquals(5_000_000L, loaded.astarTimeBudgetNanos()); // clamped to max
		assertEquals(42.5, loaded.teleportFallbackDistance(), 1e-6);
		assertFalse(loaded.hungerEnabled());
		assertTrue(loaded.autoArmorEnabled());
		assertFalse(loaded.allowTerrainModification());
		assertEquals(80, loaded.shelterScanCacheTicks());
		assertEquals(10, loaded.poiScanCacheTicks()); // clamped to min
		assertEquals(8, loaded.passivePickupIntervalTicks());
		assertEquals(100, loaded.exploreSearchRadius()); // clamped to max 100
		assertEquals(15, loaded.maxExploreSeconds()); // clamped to min 15
		assertEquals(0, loaded.withExploreSearchRadius(0).exploreSearchRadius()); // 0 disables exploration

		// 3. Corrupt JSON falls back safely to DEFAULTS without throwing
		Files.writeString(cfgFile, "{ broken json !!!", StandardCharsets.UTF_8);
		SoulMateConfig recovered = SoulMateConfig.loadOrCreate(cfgFile);
		assertEquals(SoulMateConfig.DEFAULTS, recovered);
	}

	@Test
	void brainMemoryCodecsPersistPersonalityAndSpatialMemory() {
		PersonalityProfile originalProfile = new PersonalityProfile(1.35f, 0.70f, 1.20f, 0.85f, 1.40f);
		JsonElement profileJson = BrainMemoryCodecs.PERSONALITY_CODEC
				.encodeStart(JsonOps.INSTANCE, originalProfile)
				.getOrThrow();
		PersonalityProfile decodedProfile = BrainMemoryCodecs.PERSONALITY_CODEC
				.parse(JsonOps.INSTANCE, profileJson)
				.getOrThrow();
		assertEquals(originalProfile, decodedProfile);

		SpatialMemory memory = new SpatialMemory();
		BlockPos3i chestPos = new BlockPos3i(12, 64, -8);
		BlockPos3i bedPos = new BlockPos3i(10, 64, -5);
		BlockPos3i orePos = new BlockPos3i(30, 20, -14);
		memory.rememberAnchor(PointOfInterest.Kind.CHEST, chestPos, 100L);
		memory.rememberAnchor(PointOfInterest.Kind.BED, bedPos, 110L);
		memory.rememberResource("minecraft:iron_ore", orePos, 120L);

		BrainMemoryCodecs.SpatialSnapshot snap = BrainMemoryCodecs.SpatialSnapshot.from(memory);
		JsonElement spatialJson = BrainMemoryCodecs.SPATIAL_SNAPSHOT_CODEC
				.encodeStart(JsonOps.INSTANCE, snap)
				.getOrThrow();
		BrainMemoryCodecs.SpatialSnapshot decodedSnap = BrainMemoryCodecs.SPATIAL_SNAPSHOT_CODEC
				.parse(JsonOps.INSTANCE, spatialJson)
				.getOrThrow();

		SpatialMemory restored = new SpatialMemory();
		decodedSnap.applyTo(restored);
		assertEquals(Optional.of(chestPos), restored.anchorOf(PointOfInterest.Kind.CHEST));
		assertEquals(Optional.of(bedPos), restored.anchorOf(PointOfInterest.Kind.BED));
		assertEquals(Optional.of(bedPos), restored.homeAnchor());
		assertEquals(Optional.of(orePos), restored.nearestResource("minecraft:iron_ore", new BlockPos3i(28, 20, -14), 10.0, 200L));
	}

	@Test
	void behaviorTreeRunnerStaggersPeriodicSensorsByPhaseOffset() {
		List<Long> ticksA = new ArrayList<>();
		List<Long> ticksB = new ArrayList<>();

		CompanionSensor sensorA = new CompanionSensor() {
			@Override public Identifier id() { return SoulMateMod.id("test_sensor_a"); }
			@Override public int intervalTicks() { return 10; }
			@Override public void sense(BtContext ctx) { ticksA.add(ctx.gameTime()); }
		};
		CompanionSensor sensorB = new CompanionSensor() {
			@Override public Identifier id() { return SoulMateMod.id("test_sensor_b"); }
			@Override public int intervalTicks() { return 10; }
			@Override public void sense(BtContext ctx) { ticksB.add(ctx.gameTime()); }
		};

		PrioritySelectorNode noopRoot = new PrioritySelectorNode(List.of(
				new PrioritySelectorNode.Entry(SoulMateMod.id("idle"), 10, ctx -> BtStatus.SUCCESS)));
		BehaviorTreeRunner runnerA = new BehaviorTreeRunner(noopRoot, List.of(sensorA), 1);
		BehaviorTreeRunner runnerB = new BehaviorTreeRunner(noopRoot, List.of(sensorB), 5);
		CompanionView stub = new StubCompanionView();

		for (long t = 0; t <= 40; t++) {
			runnerA.tick(stub, t);
			runnerB.tick(stub, t);
		}

		// Both respond immediately on tick 0
		assertEquals(0L, ticksA.get(0));
		assertEquals(0L, ticksB.get(0));
		assertTrue(ticksA.size() >= 3 && ticksB.size() >= 3);
		// Subsequent periodic runs must NOT align on the exact same server ticks!
		long overlapAfterInit = ticksA.stream().skip(1).filter(t -> ticksB.stream().skip(1).anyMatch(t::equals)).count();
		assertEquals(0L, overlapAfterInit, "Staggered runners should spread sensor runs across different ticks: A=" + ticksA + ", B=" + ticksB);
	}

	@Test
	void inventoryComponentBoundsAndNullSafety() {
		InventoryComponent inv = new InventoryComponent();
		assertEquals(26, InventoryComponent.SIZE);
		assertEquals(26, inv.toList().size());
		assertTrue(inv.snapshotItemCounts().isEmpty());
		assertEquals(0, inv.countPlaceableBlocks(null));
		assertTrue(inv.consumePlaceableBlock(null).isEmpty());

		// Null/empty inputs must never throw or leave null slots
		assertTrue(inv.addItem(null).isEmpty());
		assertTrue(inv.addItem(ItemStack.EMPTY).isEmpty());
		inv.setSlot(0, null);
		assertTrue(inv.getSlot(0).isEmpty());
		inv.loadFromList(null);
		inv.loadFromList(List.of());
		assertEquals(26, inv.toList().size());
	}

	@Test
	void mineBlocksPhysicalMiniGoapWalksToChestBeforeTakingTool() {
		BlockPos3i orePos = new BlockPos3i(5, 64, 0);
		BlockPos3i chestPos = new BlockPos3i(-6, 64, 0);
		List<String> actionLog = new ArrayList<>();

		StubCompanionView view = new StubCompanionView() {
			double posX = 0.0;
			boolean hasPickaxe = false;
			boolean oreBroken = false;
			boolean atChest = false;
			boolean atOre = false;

			@Override public double x() { return posX; }
			@Override public int blockX() { return (int) Math.floor(posX); }

			@Override
			public Optional<BlockPos3i> stepScanTargetBlock(BudgetedScanCursor cursor, String spec, int budget) {
				return oreBroken ? Optional.empty() : Optional.of(orePos);
			}

			@Override
			public boolean canHarvestBlock(int x, int y, int z) {
				return hasPickaxe;
			}

			@Override
			public PathStepStatus stepAStarToBlock(
					int x, int y, int z, double reach, double speed, boolean los, boolean leaves, boolean modify) {
				if (x == chestPos.x() && z == chestPos.z()) {
					if (!atChest) {
						atChest = true;
						posX = chestPos.x() + 1.0;
						actionLog.add("walk_to_chest");
						return PathStepStatus.MOVING;
					}
					return PathStepStatus.ARRIVED;
				}
				if (x == orePos.x() && z == orePos.z()) {
					atOre = true;
					posX = orePos.x() - 1.0;
					actionLog.add("walk_to_ore");
					return PathStepStatus.ARRIVED;
				}
				return PathStepStatus.ARRIVED;
			}

			@Override
			public boolean focusWorldAction(double x, double y, double z) {
				actionLog.add("focus_" + (int) Math.floor(x));
				return true;
			}

			@Override
			public boolean isBlockAirOrReplaceable(int x, int y, int z) {
				return oreBroken && x == orePos.x();
			}

			@Override
			public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) {
				return true;
			}

			@Override
			public float destroyProgressPerTick(int x, int y, int z) {
				return 1.0f;
			}

			@Override
			public boolean breakBlockWithDrops(int x, int y, int z) {
				oreBroken = true;
				actionLog.add("break_ore");
				return true;
			}

			@Override
			public BagControl bag() {
				BagControl base = super.bag();
				return new BagControl() {
					@Override public boolean equipBestToolFor(int x, int y, int z) { return base.equipBestToolFor(x, y, z); }
					@Override public int pickupNearbyItems(double radius) { return 0; }
					@Override public int offerCollectedItemsToOwner(int maxStacks) { return 0; }
					@Override public int transferMatchingItemsToOwner(String spec, int maxCount) { return 0; }
					@Override public int itemCount() { return 0; }
					@Override public int edibleCount() { return 0; }
					@Override public int placeableBlockCount() { return 0; }
					@Override public boolean tryEatFood() { return false; }
					@Override public Optional<BlockPos3i> findChestWithHarvestTool(int tx, int ty, int tz) {
						return hasPickaxe ? Optional.empty() : Optional.of(chestPos);
					}
					@Override public boolean takeHarvestToolFromChest(int cx, int cy, int cz, int tx, int ty, int tz) {
						assertTrue(atChest, "Companion MUST physically walk to chest before taking tool!");
						hasPickaxe = true;
						actionLog.add("take_tool");
						return true;
					}
				};
			}
		};

		TaskInstance task = new TaskInstance(
				MineBlocksTask.ID, Map.of("target", "minecraft:iron_ore", "count", "1"), UUID.randomUUID(), 0L);
		var node = MineBlocksTask.definition().buildSubtree(task);
		var runner = new BehaviorTreeRunner(
				new PrioritySelectorNode(List.of(new PrioritySelectorNode.Entry(MineBlocksTask.ID, 100, node))),
				List.of());

		for (long t = 0; t <= 40; t++) {
			runner.tick(view, t);
		}

		int walkChestIdx = actionLog.indexOf("walk_to_chest");
		int takeToolIdx = actionLog.indexOf("take_tool");
		int walkOreIdx = actionLog.indexOf("walk_to_ore");
		int breakOreIdx = actionLog.indexOf("break_ore");
		assertTrue(walkChestIdx >= 0, "Expected walk_to_chest in " + actionLog);
		assertTrue(takeToolIdx > walkChestIdx, "Expected take_tool AFTER walk_to_chest in " + actionLog);
		assertTrue(walkOreIdx > takeToolIdx, "Expected walk_to_ore AFTER take_tool in " + actionLog);
		assertTrue(breakOreIdx > walkOreIdx, "Expected break_ore AFTER walk_to_ore in " + actionLog);
	}

	@Test
	void baseChestDepositImpulseTriggersOnlyWhenFullAndWalksPhysically() {
		DepositToBaseChestImpulse impulse = new DepositToBaseChestImpulse();
		SpatialMemory spatial = new SpatialMemory();
		BlockPos3i chestPos = new BlockPos3i(8, 64, 0);
		spatial.rememberAnchor(PointOfInterest.Kind.CHEST, chestPos, 10L);

		int[] occupied = {10};
		boolean[] deposited = {false};
		boolean[] walked = {false};

		StubCompanionView view = new StubCompanionView() {
			double px = 0.0;
			@Override public double x() { return px; }
			@Override public PathStepStatus stepAStarToBlock(int x, int y, int z, double reach, double speed, boolean los, boolean leaves, boolean modify) {
				walked[0] = true;
				px = chestPos.x() - 1.0;
				return PathStepStatus.ARRIVED;
			}
			@Override public BagControl bag() {
				BagControl base = super.bag();
				return new BagControl() {
					@Override public boolean equipBestToolFor(int x, int y, int z) { return false; }
					@Override public int pickupNearbyItems(double radius) { return 0; }
					@Override public int offerCollectedItemsToOwner(int maxStacks) { return 0; }
					@Override public int transferMatchingItemsToOwner(String spec, int maxCount) { return 0; }
					@Override public int itemCount() { return base.itemCount(); }
					@Override public int edibleCount() { return 4; }
					@Override public int placeableBlockCount() { return 8; }
					@Override public boolean tryEatFood() { return false; }
					@Override public int occupiedSlotCount() { return occupied[0]; }
					@Override public int depositSurplusToChest(int cx, int cy, int cz) {
						assertTrue(walked[0], "Must physically walk to chest before depositing");
						deposited[0] = true;
						occupied[0] = 4;
						return 64;
					}
				};
			}
			@Override public MindControl mind() {
				return new SimpleMindControl(spatial, WorldSituation.EMPTY);
			}
		};

		BtContext ctx = simpleCtx(view, 50L);
		WorldSituation calm = new WorldSituation(
				true, 9.0, 1.0f, false, false, OwnerActivity.IDLE, false, false, 15, false, false,
				Double.MAX_VALUE, Optional.empty(), Optional.empty(), 50L);
		// Below 80% threshold -> must NOT trigger
		assertFalse(impulse.evaluate(ctx, calm, MindState.DEFAULT, new EpisodicMemory()).isEligible());

		// >= 21 occupied slots -> eligible & deposits physically
		occupied[0] = 22;
		assertTrue(impulse.evaluate(ctx, calm, MindState.DEFAULT, new EpisodicMemory()).isEligible());
		var node = impulse.createNode(ctx);
		BtStatus status = node.tick(ctx);
		assertEquals(BtStatus.SUCCESS, status);
		assertTrue(deposited[0]);
	}

	@Test
	void sleepNearbyAndRideVehicleImpulsesCooperateAndCleanupOnStop() {
		SleepNearbyImpulse sleepImpulse = new SleepNearbyImpulse();
		RideVehicleWithOwnerImpulse rideImpulse = new RideVehicleWithOwnerImpulse();
		SpatialMemory spatial = new SpatialMemory();
		BlockPos3i bedPos = new BlockPos3i(2, 64, 0);
		BlockPos3i boatPos = new BlockPos3i(2, 64, 0);

		boolean[] sleeping = {false};
		boolean[] riding = {false};
		boolean[] ownerRiding = {true};
		WorldSituation[] currentSituation = {new WorldSituation(
				true, 9.0, 1.0f, false, false, OwnerActivity.SLEEPING, false, true, 10, true, false,
				Double.MAX_VALUE, Optional.empty(), Optional.empty(), 100L)};

		StubCompanionView view = new StubCompanionView() {
			@Override public BodyControl body() {
				BodyControl base = super.body();
				return new BodyControl() {
					@Override public double x() { return base.x(); }
					@Override public double y() { return base.y(); }
					@Override public double eyeY() { return base.eyeY(); }
					@Override public double z() { return base.z(); }
					@Override public int blockX() { return base.blockX(); }
					@Override public int blockY() { return base.blockY(); }
					@Override public int blockZ() { return base.blockZ(); }
					@Override public float health() { return base.health(); }
					@Override public float maxHealth() { return base.maxHealth(); }
					@Override public boolean isInWater() { return false; }
					@Override public void lookAt(double x, double y, double z) {}
					@Override public boolean focusWorldAction(double x, double y, double z) { return true; }
					@Override public void swingHand() {}
					@Override public boolean isSleeping() { return sleeping[0]; }
					@Override public boolean startSleepingAt(int bx, int by, int bz) { sleeping[0] = true; return true; }
					@Override public void stopSleeping() { sleeping[0] = false; }
					@Override public boolean isRidingVehicle() { return riding[0]; }
					@Override public boolean isOwnerRidingVehicle() { return ownerRiding[0]; }
					@Override public Optional<BlockPos3i> findCoopVehiclePos() { return Optional.of(boatPos); }
					@Override public boolean mountCoopVehicle() { riding[0] = true; return true; }
					@Override public void dismountVehicle() { riding[0] = false; }
				};
			}
			@Override public WorldControl world() {
				WorldControl base = super.world();
				return new WorldControl() {
					@Override public boolean canHarvestBlock(int x, int y, int z) { return base.canHarvestBlock(x, y, z); }
					@Override public float destroyProgressPerTick(int x, int y, int z) { return base.destroyProgressPerTick(x, y, z); }
					@Override public void showBreakStage(int x, int y, int z, int stage) {}
					@Override public boolean breakBlockWithDrops(int x, int y, int z) { return false; }
					@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return false; }
					@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) { return true; }
					@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return false; }
					@Override public boolean huntWildFoodTarget(int entityId) { return false; }
					@Override public Optional<BlockPos3i> findNearestFreeBed(int radius) { return Optional.of(bedPos); }
				};
			}
			@Override public MindControl mind() {
				return new SimpleMindControl(spatial, currentSituation[0]);
			}
		};

		BtContext ctx = simpleCtx(view, 100L);
		// 1. SleepNearbyImpulse sleeps when owner sleeps and wakes onStop
		assertTrue(sleepImpulse.evaluate(ctx, currentSituation[0], MindState.DEFAULT, new EpisodicMemory()).isEligible());
		var sleepNode = sleepImpulse.createNode(ctx);
		assertEquals(BtStatus.RUNNING, sleepNode.tick(ctx));
		assertTrue(sleeping[0], "Companion should enter sleep on free bed");
		sleepNode.onStop(ctx);
		assertFalse(sleeping[0], "Companion must wake cleanly onStop");

		// 2. RideVehicleWithOwnerImpulse boards boat and dismounts when owner exits
		currentSituation[0] = new WorldSituation(
				true, 4.0, 1.0f, false, false, OwnerActivity.IDLE, false, false, 15, false, false,
				Double.MAX_VALUE, Optional.empty(), Optional.empty(), 110L);
		assertTrue(rideImpulse.evaluate(ctx, currentSituation[0], MindState.DEFAULT, new EpisodicMemory()).isEligible());
		var rideNode = rideImpulse.createNode(ctx);
		assertEquals(BtStatus.RUNNING, rideNode.tick(ctx));
		assertTrue(riding[0], "Companion should board owner's coop boat");

		ownerRiding[0] = false;
		assertEquals(BtStatus.SUCCESS, rideNode.tick(ctx));
		assertFalse(riding[0], "Companion must dismount automatically when owner leaves boat");
	}

	@Test
	void findFoodUsesRangedHuntWhenNoMeleeWeapon() {
		BlockPos3i pigPos = new BlockPos3i(9, 64, 0);
		boolean[] huntedAtRange = {false};
		boolean[] walkedCloser = {false};

		StubCompanionView view = new StubCompanionView() {
			boolean pigDead = false;
			@Override public Optional<FoodTarget> findSafeFoodTarget(double radius) {
				return pigDead ? Optional.empty() : Optional.of(new FoodTarget(FoodTarget.Kind.WILD_ANIMAL, pigPos, 42));
			}
			@Override public Optional<BlockPos3i> findLivingEntityPos(int entityId) {
				return pigDead ? Optional.empty() : Optional.of(pigPos);
			}
			@Override public PathStepStatus stepAStarToBlock(int x, int y, int z, double reach, double speed, boolean los, boolean leaves, boolean modify) {
				walkedCloser[0] = true;
				return PathStepStatus.MOVING;
			}
			@Override public boolean huntWildFoodTarget(int entityId) {
				huntedAtRange[0] = true;
				pigDead = true;
				return true;
			}
			@Override public BagControl bag() {
				BagControl base = super.bag();
				return new BagControl() {
					@Override public boolean equipBestToolFor(int x, int y, int z) { return false; }
					@Override public int pickupNearbyItems(double radius) { return 0; }
					@Override public int offerCollectedItemsToOwner(int maxStacks) { return 0; }
					@Override public int transferMatchingItemsToOwner(String spec, int maxCount) { return 0; }
					@Override public int itemCount() { return base.itemCount(); }
					@Override public int edibleCount() { return pigDead ? 2 : 0; }
					@Override public int placeableBlockCount() { return 0; }
					@Override public boolean tryEatFood() { return false; }
					@Override public boolean preferRangedHunting() { return true; }
				};
			}
		};

		TaskInstance task = new TaskInstance(
				com.soulmate.feature.tasks.FindFoodTask.ID, Map.of("count", "1"), UUID.randomUUID(), 0L);
		var node = com.soulmate.feature.tasks.FindFoodTask.definition().buildSubtree(task);
		var runner = new BehaviorTreeRunner(
				new PrioritySelectorNode(List.of(new PrioritySelectorNode.Entry(com.soulmate.feature.tasks.FindFoodTask.ID, 100, node))),
				List.of());

		for (long t = 0; t <= 12; t++) {
			runner.tick(view, t);
		}
		assertTrue(huntedAtRange[0], "Companion without melee weapon should shoot pig at 9 blocks via bow");
		assertFalse(walkedCloser[0], "Companion should not walk into melee range when within 12.5-block bow LOS");
	}

	@Test
	void frontierExploreHelperPrioritizesSpatialMemoryTriggersRollingRescanAndSurvivesPause() {
		SpatialMemory spatial = new SpatialMemory();
		BlockPos3i rememberedSpot = new BlockPos3i(0, 64, 22);
		spatial.rememberResource("logs", rememberedSpot, 10L);

		List<BlockPos3i> visitedTargets = new ArrayList<>();
		double[] pos = {0.0, 0.0};

		StubCompanionView view = new StubCompanionView() {
			@Override public double x() { return pos[0]; }
			@Override public double z() { return pos[1]; }
			@Override public int blockX() { return (int) Math.floor(pos[0]); }
			@Override public int blockZ() { return (int) Math.floor(pos[1]); }
			@Override public MindControl mind() { return new SimpleMindControl(spatial, WorldSituation.EMPTY); }
			@Override public WorldControl world() {
				WorldControl base = super.world();
				return new WorldControl() {
					@Override public boolean canHarvestBlock(int x, int y, int z) { return base.canHarvestBlock(x, y, z); }
					@Override public float destroyProgressPerTick(int x, int y, int z) { return base.destroyProgressPerTick(x, y, z); }
					@Override public void showBreakStage(int x, int y, int z, int stage) {}
					@Override public boolean breakBlockWithDrops(int x, int y, int z) { return false; }
					@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return false; }
					@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) { return true; }
					@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return false; }
					@Override public boolean huntWildFoodTarget(int entityId) { return false; }
					@Override public int effectiveExploreRadius() { return 26; }
					@Override public long maxExploreTicks() { return 600L; }
					@Override public Optional<BlockPos3i> resolveExploreWaypoint(BlockPos3i origin, int ox, int oz, boolean preferUnderground) {
						return Optional.of(new BlockPos3i(origin.x() + ox, origin.y(), origin.z() + oz));
					}
				};
			}
			@Override public PathStepStatus stepAStarToBlock(
					int x, int y, int z, double reach, double speed, boolean los, boolean leaves, boolean modify) {
				BlockPos3i target = new BlockPos3i(x, y, z);
				if (visitedTargets.isEmpty() || !visitedTargets.get(visitedTargets.size() - 1).equals(target)) {
					visitedTargets.add(target);
				}
				// Step 12 blocks closer on first move to trigger rolling rescan, then arrive
				double dx = x - pos[0];
				double dz = z - pos[1];
				double dist = Math.hypot(dx, dz);
				if (dist > 14.0) {
					pos[0] += (dx / dist) * 12.0;
					pos[1] += (dz / dist) * 12.0;
					return PathStepStatus.MOVING;
				}
				pos[0] = x;
				pos[1] = z;
				return PathStepStatus.ARRIVED;
			}
		};

		FrontierExploreHelper helper = new FrontierExploreHelper();
		assertTrue(helper.tryStart(view, 100L, "logs", false));
		assertEquals(26, helper.effectiveRadiusUsed());

		// Tick 1: moves 12 blocks toward Priority #0 remembered SpatialMemory spot (0, 64, 30)
		assertEquals(FrontierExploreHelper.StepOutcome.EXPLORING, helper.tick(simpleCtx(view, 102L)));
		assertEquals(rememberedSpot, visitedTargets.get(0), "Remembered SpatialMemory spot must be visited FIRST");

		// Tick 2: moved >= 10.5 blocks since last scan -> must request rolling READY_TO_RESCAN
		assertEquals(FrontierExploreHelper.StepOutcome.READY_TO_RESCAN, helper.tick(simpleCtx(view, 104L)));

		// Pause for combat/hunger interrupt -> must preserve active state & remaining waypoints!
		helper.onPause(simpleCtx(view, 106L));
		assertTrue(helper.isActive(), "onPause must keep exploration active with remaining waypoints");

		// Continue until all waypoints exhaust cleanly
		FrontierExploreHelper.StepOutcome outcome = FrontierExploreHelper.StepOutcome.EXPLORING;
		for (long t = 108L; t <= 500L && outcome != FrontierExploreHelper.StepOutcome.EXHAUSTED; t += 2L) {
			outcome = helper.tick(simpleCtx(view, t));
		}
		assertEquals(FrontierExploreHelper.StepOutcome.EXHAUSTED, outcome, "Helper must exhaust after visiting all planned waypoints");
		assertTrue(helper.isExhausted());
		assertTrue(visitedTargets.size() >= 5, "Expected remembered spot + 4 ring-1 sectors, got " + visitedTargets);
	}

	@Test
	void memoryV2DimensionIsolationMultiChestDangerZonesAndCodecRoundTrip() {
		SpatialMemory memory = new SpatialMemory();
		BlockPos3i origin = new BlockPos3i(0, 64, 0);
		BlockPos3i oresChest = new BlockPos3i(4, 64, 0);
		BlockPos3i woodChest = new BlockPos3i(10, 64, 0);
		BlockPos3i toolsChest = new BlockPos3i(12, 64, 0);
		BlockPos3i portalOverworld = new BlockPos3i(20, 64, 0);
		BlockPos3i dangerSpot = new BlockPos3i(-12, 64, 5);

		memory.setActiveDimension("minecraft:overworld");
		memory.rememberChest(oresChest, Set.of(ChestCategory.ORES), 100L);
		memory.rememberChest(woodChest, Set.of(ChestCategory.WOOD), 105L);
		memory.rememberChest(toolsChest, Set.of(ChestCategory.TOOLS), 110L);
		memory.rememberAnchor(PointOfInterest.Kind.NETHER_PORTAL, portalOverworld, 115L);
		memory.rememberDangerZone(dangerSpot, "lava", 1.8f, 400L, 120L);

		// Thematic chest sorting chooses WOOD chest even though ORES chest is closer!
		assertEquals(Optional.of(woodChest), memory.findBestChestForCategory(ChestCategory.WOOD, origin, 24.0, 130L));
		assertEquals(Optional.of(oresChest), memory.findBestChestForCategory(ChestCategory.ORES, origin, 24.0, 130L));
		// Tool chest lookup prioritizes TOOLS-tagged chest first!
		List<BlockPos3i> toolChests = memory.findToolChests(origin, 24.0, 130L);
		assertEquals(toolsChest, toolChests.get(0));

		// Danger zone active before TTL, expires cleanly past TTL
		assertTrue(memory.nearestDangerZone(origin, 20.0, 200L).isPresent());
		assertTrue(memory.nearestDangerZone(origin, 20.0, 600L).isEmpty());
		// Re-add danger zone for serialization test
		memory.rememberDangerZone(dangerSpot, "death:mob", 2.5f, 5000L, 610L);

		// Dimension isolation: Nether must NOT see Overworld chests, portals, or dangers!
		BlockPos3i netherPortal = new BlockPos3i(3, 70, 3);
		memory.setActiveDimension("minecraft:the_nether");
		assertTrue(memory.rememberedChests().isEmpty());
		assertTrue(memory.anchorOf(PointOfInterest.Kind.NETHER_PORTAL).isEmpty());
		assertTrue(memory.activeDangerZones(620L).isEmpty());
		memory.rememberAnchor(PointOfInterest.Kind.NETHER_PORTAL, netherPortal, 620L);
		assertEquals(Optional.of(netherPortal), memory.anchorOf(PointOfInterest.Kind.NETHER_PORTAL));

		// Full DFU codec round-trip across both dimensions
		BrainMemoryCodecs.SpatialSnapshot snap = BrainMemoryCodecs.SpatialSnapshot.from(memory);
		JsonElement json = BrainMemoryCodecs.SPATIAL_SNAPSHOT_CODEC.encodeStart(JsonOps.INSTANCE, snap).getOrThrow();
		BrainMemoryCodecs.SpatialSnapshot decoded = BrainMemoryCodecs.SPATIAL_SNAPSHOT_CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();

		SpatialMemory restored = new SpatialMemory();
		decoded.applyTo(restored);
		restored.setActiveDimension("minecraft:overworld");
		assertEquals(3, restored.rememberedChests().size());
		assertEquals(Optional.of(woodChest), restored.findBestChestForCategory(ChestCategory.WOOD, origin, 24.0, 630L));
		assertEquals(Optional.of(portalOverworld), restored.anchorOf(PointOfInterest.Kind.NETHER_PORTAL));
		assertEquals(1, restored.activeDangerZones(630L).size());

		restored.setActiveDimension("minecraft:the_nether");
		assertEquals(Optional.of(netherPortal), restored.anchorOf(PointOfInterest.Kind.NETHER_PORTAL));
		assertTrue(restored.rememberedChests().isEmpty());
	}

	@Test
	void longTermMemoryPersistenceMilestonesStatsAndAdaptivePersonality() {
		LongTermMemory lt = new LongTermMemory();
		UUID wolfUuid = UUID.randomUUID();
		lt.observeDayCount(0L, 100L);
		lt.observeDayCount(2L, 50000L);
		lt.recordMobKill(120L);
		lt.recordOwnerRescue(140L, "creeper_save");
		lt.recordBlockMined("minecraft:diamond_ore", 160L);
		lt.recordTaskCompleted("chop_wood", 180L);
		lt.recordExplorationSuccess("logs", 200L);
		lt.observeFavoredFood("minecraft:cooked_beef");
		lt.observeFavoredFood("minecraft:cooked_beef");
		lt.rememberOwnerPet(wolfUuid);

		assertEquals(3, lt.stats().daysTogether());
		assertEquals(1, lt.stats().mobsKilledTogether());
		assertEquals(1, lt.stats().timesRescuedOwner());
		assertEquals(1, lt.stats().blocksMinedTogether());
		assertEquals(1, lt.stats().tasksCompleted());
		assertEquals(1, lt.stats().explorationsCompleted());
		assertTrue(lt.hasMilestone("first_day"));
		assertTrue(lt.hasMilestone("first_mob_defeated"));
		assertTrue(lt.hasMilestone("first_creeper_save"));
		assertTrue(lt.hasMilestone("first_diamond"));
		assertTrue(lt.hasMilestone("first_exploration_find"));
		assertEquals(Optional.of("minecraft:cooked_beef"), lt.favoredFoodId());
		assertTrue(lt.isRememberedOwnerPet(wolfUuid));

		// Codec round-trip
		JsonElement json = BrainMemoryCodecs.LONG_TERM_MEMORY_CODEC
				.encodeStart(JsonOps.INSTANCE, lt.snapshot()).getOrThrow();
		LongTermMemory.Snapshot decoded = BrainMemoryCodecs.LONG_TERM_MEMORY_CODEC
				.parse(JsonOps.INSTANCE, json).getOrThrow();
		LongTermMemory restored = new LongTermMemory();
		restored.applySnapshot(decoded);
		assertEquals(lt.stats(), restored.stats());
		assertEquals(lt.milestones().size(), restored.milestones().size());
		assertEquals(lt.favoredFoodId(), restored.favoredFoodId());
		assertTrue(restored.isRememberedOwnerPet(wolfUuid));

		// Adaptive PersonalityProfile drift stays bounded within [0.65, 1.35]
		PersonalityProfile p = PersonalityProfile.BALANCED;
		for (int i = 0; i < 100; i++) {
			p = p.drift(0.02f, 0.02f, -0.02f, 0.0f, 0.01f);
		}
		assertEquals(PersonalityProfile.ADAPTIVE_MAX, p.curiosity(), 1e-5f);
		assertEquals(PersonalityProfile.ADAPTIVE_MAX, p.bravery(), 1e-5f);
		assertEquals(PersonalityProfile.ADAPTIVE_MIN, p.sociability(), 1e-5f);
		assertEquals(1.0f, p.playfulness(), 1e-5f);
		assertEquals(PersonalityProfile.ADAPTIVE_MAX, p.carefulness(), 1e-5f);
	}

	@Test
	void pluggableMemoryStorePersistsCustomModulesPreservesUnknownAddonsAndDispatchesEvents() {
		// Custom addon-style reactive memory module (zero core edits required!)
		final class CounterMemory implements MemoryModule {
			int eventCount;
			String lastDim = "";
			CounterMemory() {}
			CounterMemory(int count) { this.eventCount = count; }
			@Override public void onMemoryEvent(MemoryEvent event) { eventCount++; }
			@Override public void onDimensionChanged(String dim) { lastDim = dim; }
			@Override public boolean isEmpty() { return eventCount == 0; }
			@Override public String describeForDialogue() { return "events=" + eventCount; }
		}
		Codec<CounterMemory> counterCodec = Codec.INT.xmap(CounterMemory::new, m -> m.eventCount);
		MemoryModuleType<CounterMemory> counterType = MemoryModuleType.reactive(
				SoulMateMod.id("test_counter"), CounterMemory::new, counterCodec);
		MemoryModuleType<CounterMemory> tempOnDeathType = new MemoryModuleType<>(
				SoulMateMod.id("test_temp"), CounterMemory::new, counterCodec, false, false);
		MemoryModuleType<CounterMemory> ramOnlyType = MemoryModuleType.ephemeral(
				SoulMateMod.id("test_ram"), CounterMemory::new);

		MemoryStore store = new MemoryStore();
		EpisodicMemory episodic = new EpisodicMemory(16, store::onMemoryEvent);
		// Preload with unknown uninstalled-addon data + eager init of reactive module
		store.loadEncoded(Map.of("uninstalled_addon:deals", "{\"trades\":7}"), List.of(WaypointMemory.TYPE, counterType));

		// Reactive module receives events & dimension changes automatically without explicit get()
		episodic.record(MemoryEvent.of(MemoryEventType.TASK_COMPLETED, "chop", 10L, 5));
		store.onDimensionChanged("minecraft:the_nether");
		assertEquals(1, store.get(counterType).eventCount);
		assertEquals("minecraft:the_nether", store.get(counterType).lastDim);

		// Built-in pluggable WaypointMemory works cleanly per dimension
		WaypointMemory wp = store.get(WaypointMemory.TYPE);
		BlockPos3i portalPos = new BlockPos3i(42, 70, -18);
		wp.rememberWaypoint("fortress_gate", portalPos, 50L);
		assertEquals(Optional.of(portalPos), wp.getWaypoint("fortress_gate").map(WaypointMemory.Waypoint::pos));

		store.get(tempOnDeathType).eventCount = 3;
		store.get(ramOnlyType).eventCount = 9;
		assertTrue(store.compactSummary().contains("waypoints{fortress_gate}"));
		assertTrue(store.compactSummary().contains("test_counter{events=1}"));

		// World reload encoding keeps persistent + tempOnDeath + unknown addon, omits RAM-only
		Map<String, String> worldSave = store.encodeAll(false);
		assertTrue(worldSave.containsKey(WaypointMemory.ID.toString()));
		assertTrue(worldSave.containsKey(counterType.id().toString()));
		assertTrue(worldSave.containsKey(tempOnDeathType.id().toString()));
		assertFalse(worldSave.containsKey(ramOnlyType.id().toString()));
		assertEquals("{\"trades\":7}", worldSave.get("uninstalled_addon:deals"));

		// Respawn encoding drops persistAcrossRespawn=false module while keeping persistent + unknown addon
		Map<String, String> respawnSave = store.encodeAll(true);
		assertFalse(respawnSave.containsKey(tempOnDeathType.id().toString()));
		assertTrue(respawnSave.containsKey(WaypointMemory.ID.toString()));
		assertEquals("{\"trades\":7}", respawnSave.get("uninstalled_addon:deals"));

		// Restore into fresh MemoryStore & verify typed round-trip
		MemoryStore restored = new MemoryStore();
		restored.loadEncoded(worldSave, List.of(WaypointMemory.TYPE, counterType));
		restored.onDimensionChanged("minecraft:the_nether");
		assertEquals(1, restored.get(counterType).eventCount);
		assertEquals(Optional.of(portalPos),
				restored.get(WaypointMemory.TYPE).getWaypoint("fortress_gate").map(WaypointMemory.Waypoint::pos));
		assertEquals(3, restored.get(tempOnDeathType).eventCount);
		assertEquals(0, restored.get(ramOnlyType).eventCount);
		assertEquals("{\"trades\":7}", restored.encodeAll(false).get("uninstalled_addon:deals"));
	}

	private static BtContext simpleCtx(CompanionView view, long gameTime) {
		var bb = new com.soulmate.ai.bt.engine.Blackboard();
		return new BtContext() {
			@Override public CompanionView companion() { return view; }
			@Override public com.soulmate.api.bt.BtBlackboard blackboard() { return bb; }
			@Override public long gameTime() { return gameTime; }
			@Override public long deltaTicks() { return 2L; }
		};
	}

	private static final class SimpleMindControl implements MindControl {
		private final SpatialMemory spatial;
		private WorldSituation situation;
		private final EpisodicMemory memory = new EpisodicMemory();

		SimpleMindControl(SpatialMemory spatial, WorldSituation situation) {
			this.spatial = spatial;
			this.situation = situation;
		}

		@Override public WorldSituation situation() { return situation; }
		@Override public void updateSituation(WorldSituation s) { this.situation = s; }
		@Override public MindState state() { return MindState.DEFAULT; }
		@Override public void adjustMood(float delta) {}
		@Override public void adjustTrust(float delta) {}
		@Override public void adjustEnergy(float delta) {}
		@Override public com.soulmate.api.mind.EpisodicMemoryView memory() { return memory; }
		@Override public void reportUtilityDebug(String summary) {}
		@Override public void consumeOwnerCrouchGreeting() {}
		@Override public SpatialMemoryView spatialMemory() { return spatial; }
		@Override public CompanionStance stance() { return CompanionStance.FOLLOW; }
	}

	private static class StubCompanionView extends com.soulmate.testutil.BaseStubCompanionView {
		@Override public UUID companionUuid() { return UUID.randomUUID(); }
		@Override public UUID ownerUuid() { return UUID.randomUUID(); }
		@Override public int generationId() { return 1; }
		@Override public double x() { return 0; }
		@Override public double y() { return 64; }
		@Override public double eyeY() { return 65.6; }
		@Override public double z() { return 0; }
		@Override public int blockX() { return 0; }
		@Override public int blockY() { return 64; }
		@Override public int blockZ() { return 0; }
		@Override public float health() { return 20; }
		@Override public float maxHealth() { return 20; }
		@Override public boolean isInImmediateDanger() { return false; }
		@Override public boolean escapeDanger() { return false; }
		@Override public boolean tryEatFood() { return false; }
		@Override public boolean isOwnerOnline() { return true; }
		@Override public boolean isOwnerInSameDimension() { return true; }
		@Override public double ownerX() { return 1; }
		@Override public double ownerY() { return 64; }
		@Override public double ownerZ() { return 1; }
		@Override public double ownerEyeY() { return 65.6; }
		@Override public double distanceToOwnerSq() { return 2.0; }
		@Override public boolean navigateToOwner(double speedModifier) { return true; }
		@Override public PathStepStatus stepAStarToBlock(int x, int y, int z, double reach, double speed, boolean los, boolean leaves, boolean modify) { return PathStepStatus.ARRIVED; }
		@Override public void stopNavigation() {}
		@Override public boolean isNavigating() { return false; }
		@Override public void lookAt(double x, double y, double z) {}
		@Override public void swingHand() {}
		@Override public boolean teleportNearOwner() { return true; }
		@Override public boolean equipBestToolFor(int x, int y, int z) { return false; }
		@Override public boolean canHarvestBlock(int x, int y, int z) { return true; }
		@Override public float destroyProgressPerTick(int x, int y, int z) { return 0.5f; }
		@Override public void showBreakStage(int x, int y, int z, int stage) {}
		@Override public boolean breakBlockWithDrops(int x, int y, int z) { return true; }
		@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return false; }
		@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) { return true; }
		@Override public Optional<BlockPos3i> stepScanNaturalLog(BudgetedScanCursor cursor, int budget) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> findAdjacentNaturalLog(BlockPos3i origin) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> stepScanTargetBlock(BudgetedScanCursor cursor, String spec, int budget) { return Optional.empty(); }
		@Override public Optional<BlockPos3i> findAdjacentTargetBlock(BlockPos3i origin, String spec) { return Optional.empty(); }
		@Override public Optional<FoodTarget> findSafeFoodTarget(double radius) { return Optional.empty(); }
		@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return false; }
		@Override public boolean huntWildFoodTarget(int entityId) { return false; }
		@Override public int pickupNearbyItems(double radius) { return 0; }
		@Override public int offerCollectedItemsToOwner(int maxStacks) { return 0; }
		@Override public Map<String, Integer> snapshotInventoryCounts() { return Map.of(); }
		@Override public int offerGainedItemsToOwner(Map<String, Integer> beforeCounts, String optionalItemSpec) { return 0; }
		@Override public int inventoryItemCount() { return 0; }
		@Override public int edibleItemCount() { return 0; }
		@Override public int countMatchingItems(String itemOrTagSpec) { return 0; }
		@Override public int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount) { return 0; }
		@Override public boolean assistOwnerAgainstHostiles(double radius) { return false; }
		@Override public Optional<TaskInstance> activeTask() { return Optional.empty(); }
		@Override public boolean enqueueOrder(Identifier taskId, Map<String, String> params) { return false; }
		@Override public void completeActiveTask(String summary) {}
		@Override public void failActiveTask(String reason) {}
		@Override public Optional<ActiveRequest> activeRequest() { return Optional.empty(); }
		@Override public void completeActiveRequest(String summary) {}
		@Override public void failActiveRequest(String reason) {}
		@Override public void notifyOwner(String message) {}
		@Override public void playVoice(VoiceEvent event) {}
	}
}
