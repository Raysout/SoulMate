package com.soulmate.core;

import com.mojang.serialization.JsonOps;
import com.soulmate.SoulMateMod;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.core.component.TaskQueueComponent;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Wave2And3FixesTest {
	@Test
	void taskQueueSnapshotRoundTripsActiveAndPendingTasksViaCodec() {
		UUID owner = UUID.randomUUID();
		TaskQueueComponent queue = new TaskQueueComponent();
		TaskInstance active = new TaskInstance(SoulMateMod.id("mine_blocks"), Map.of("target", "minecraft:iron_ore", "count", "8"), owner, 100L);
		TaskInstance queued = new TaskInstance(SoulMateMod.id("chop_wood"), Map.of("count", "5"), owner, 120L);
		assertTrue(queue.enqueue(active));
		assertTrue(queue.enqueue(queued));

		TaskQueueComponent.Snapshot snap = queue.snapshot();
		var encoded = TaskQueueComponent.Snapshot.CODEC.encodeStart(JsonOps.INSTANCE, snap).result().orElseThrow();
		TaskQueueComponent.Snapshot decoded = TaskQueueComponent.Snapshot.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();

		TaskQueueComponent restored = new TaskQueueComponent();
		restored.applySnapshot(decoded);
		assertEquals(active, restored.activeTask().orElseThrow());
		assertEquals(1, restored.pendingCount());
		restored.completeActive("Done");
		assertEquals(queued, restored.activeTask().orElseThrow());
	}
}
