package com.soulmate.core;

import com.mojang.serialization.JsonOps;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.core.component.TaskQueueComponent;
import com.soulmate.core.pathing.CompanionNavigationService;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.core.util.BuildingStructureGuard;
import com.soulmate.core.world.DeathLootProtectionTracker;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinusyFixesTest {

	@AfterEach
	void cleanup() {
		DeathLootProtectionTracker.clearAll();
	}

	@Test
	void deathLootProtectionBlocksOtherCompanionsButAllowsVictimOwnCompanion() {
		UUID victim = UUID.randomUUID();
		UUID otherOwner = UUID.randomUUID();
		UUID dropUuid = UUID.randomUUID();
		String overworld = "minecraft:overworld";

		DeathLootProtectionTracker.recordDeathZone(overworld, 100.0, 64.0, -50.0, victim, 1000L, 600L);
		DeathLootProtectionTracker.recordProtectedDrop(dropUuid, victim, 1000L, 600L);

		// Another player's companion must NOT pick up death loot inside the zone or by drop UUID
		assertTrue(DeathLootProtectionTracker.isProtectedFromCompanion(
				otherOwner, UUID.randomUUID(), overworld, 102.0, 64.0, -49.0, 1050L));
		assertTrue(DeathLootProtectionTracker.isProtectedFromCompanion(
				otherOwner, dropUuid, overworld, 500.0, 64.0, 500.0, 1050L));

		// Victim's own companion IS allowed to help recover their owner's drops
		assertFalse(DeathLootProtectionTracker.isProtectedFromCompanion(
				victim, dropUuid, overworld, 102.0, 64.0, -49.0, 1050L));

		// Different dimension or far away (untracked drop) is unaffected
		assertFalse(DeathLootProtectionTracker.isProtectedFromCompanion(
				otherOwner, UUID.randomUUID(), "minecraft:the_nether", 100.0, 64.0, -50.0, 1050L));
		assertFalse(DeathLootProtectionTracker.isProtectedFromCompanion(
				otherOwner, UUID.randomUUID(), overworld, 200.0, 64.0, -50.0, 1050L));

		// After TTL expires, protection clears
		assertFalse(DeathLootProtectionTracker.isProtectedFromCompanion(
				otherOwner, dropUuid, overworld, 100.0, 64.0, -50.0, 1700L));
	}

	@Test
	void buildingStructureGuardProtectsOnlyCraftedBlocksNearLivingMarkers() {
		assertTrue(BuildingStructureGuard.isProtectedByLivingMarkers(true, 1));
		assertFalse(BuildingStructureGuard.isProtectedByLivingMarkers(true, 0));
		assertFalse(BuildingStructureGuard.isProtectedByLivingMarkers(false, 5));
	}

	@Test
	void worldCompanionManagerCodecPersistsTaskQueuesSeparatelyFromRecord() {
		UUID playerUuid = UUID.randomUUID();
		TaskInstance active = new TaskInstance(
				Identifier.fromNamespaceAndPath("soulmate", "mine_blocks"),
				Map.of("target", "minecraft:iron_ore", "count", "4"),
				playerUuid,
				120L);
		TaskInstance queued = new TaskInstance(
				Identifier.fromNamespaceAndPath("soulmate", "chop_wood"),
				Map.of("count", "6"),
				playerUuid,
				125L);
		TaskQueueComponent.Snapshot snap = new TaskQueueComponent.Snapshot(Optional.of(active), List.of(queued), "Running");
		Map<UUID, TaskQueueComponent.Snapshot> map = Map.of(playerUuid, snap);

		var encoded = TaskQueueComponent.Snapshot.MAP_CODEC.encodeStart(JsonOps.INSTANCE, map).getOrThrow();
		Map<UUID, TaskQueueComponent.Snapshot> decoded = TaskQueueComponent.Snapshot.MAP_CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();

		TaskQueueComponent.Snapshot restored = decoded.get(playerUuid);
		assertTrue(restored != null && restored.activeTask().isPresent());
		assertEquals("mine_blocks", restored.activeTask().get().taskId().getPath());
		assertEquals(1, restored.pending().size());
		assertEquals("chop_wood", restored.pending().get(0).taskId().getPath());
	}

	@Test
	void reachabilityDistinguishesBudgetExhaustedFromUnreachable() {
		assertEquals(3, CompanionNavigationService.Reachability.values().length);
		assertTrue(CompanionNavigationService.Reachability.BUDGET_EXHAUSTED != CompanionNavigationService.Reachability.UNREACHABLE);
	}
}
