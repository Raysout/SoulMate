package com.soulmate.core;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.composite.PrioritySelectorNode;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.mind.SpatialMemory;
import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BehaviorBranch;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.CompanionSensor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.view.BagControl;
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
				  "passivePickupIntervalTicks": 8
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

	private static class StubCompanionView implements CompanionView {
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
