package com.soulmate.core;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.EpisodicMemory;
import com.soulmate.ai.mind.LongTermMemory;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.MindStateComponent;
import com.soulmate.registry.VoicePackRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase3MemoryAndPathingTest {
	@Test
	void longTermMemoryEvictsOldestMilestoneWhenFull() {
		LongTermMemory mem = new LongTermMemory();
		for (int i = 0; i < LongTermMemory.MAX_MILESTONES; i++) {
			assertTrue(mem.recordMilestone("m_" + i, "d", i));
		}
		assertTrue(mem.recordMilestone("m_new", "newest", 999L));
		assertEquals(LongTermMemory.MAX_MILESTONES, mem.milestones().size());
		assertFalse(mem.hasMilestone("m_0"), "Oldest milestone should be evicted");
		assertTrue(mem.hasMilestone("m_new"), "Newest milestone should be kept");
	}

	@Test
	void episodicMemoryProtectsHighImportanceAndDeduplicatesAcrossWindow() {
		EpisodicMemory mem = new EpisodicMemory(3);
		mem.record(MemoryEvent.of(MemoryEventType.OWNER_HURT, "crit", 10L, 9));
		mem.record(MemoryEvent.of(MemoryEventType.WEATHER_CHANGED, "rain", 15L, 3));
		mem.record(MemoryEvent.of(MemoryEventType.NIGHT_FELL, "night", 20L, 4));
		// Duplicate of rain (non-adjacent!) within 40 ticks should dedup without growing size
		mem.record(MemoryEvent.of(MemoryEventType.WEATHER_CHANGED, "rain", 30L, 3));
		assertEquals(3, mem.size());
		// Adding a 4th event should evict low-importance NIGHT_FELL/WEATHER_CHANGED, NOT importance-9 OWNER_HURT
		mem.record(MemoryEvent.of(MemoryEventType.TASK_COMPLETED, "chop", 100L, 5));
		assertEquals(3, mem.size());
		assertTrue(mem.latestOfType(MemoryEventType.OWNER_HURT).isPresent());
	}

	@Test
	void mindStateDriftsMoodSmoothlyTowardBaseline() {
		MindStateComponent comp = new MindStateComponent();
		comp.apply(new MindState(-0.5f, 25.0f, 1.0f));
		comp.driftMoodTowardBaseline(0.10f);
		assertEquals(-0.4f, comp.snapshot().mood(), 1e-4f);
		comp.driftMoodTowardBaseline(1.0f);
		assertEquals(MindState.DEFAULT.mood(), comp.snapshot().mood(), 1e-4f);
	}

	@Test
	void customVoicePackLoaderResolvesFolderWithSpacesAndUppercase(@TempDir Path tempDir) throws Exception {
		Path spacedDir = tempDir.resolve("My Custom Voice");
		Files.createDirectories(spacedDir);
		Files.write(spacedDir.resolve("greeting.ogg"), new byte[] {0x4F, 0x67, 0x67, 0x53});

		VoicePackRegistry registry = new VoicePackRegistry();
		assertEquals(1, CustomVoicePackLoader.scanAndRegister(tempDir, registry));
		VoicePack pack = registry.get(SoulMateMod.id("custom_voice/mycustomvoice")).orElseThrow();

		Path resolved = CustomVoicePackLoader.resolveCustomOggFile(tempDir, pack.id(), VoiceEvent.GREETING).orElseThrow();
		assertEquals(spacedDir.resolve("greeting.ogg").toAbsolutePath().normalize(), resolved);
	}

	@Test
	void soulMateEventsReturnWorkingUnsubscribeHandle() throws Exception {
		AtomicInteger calls = new AtomicInteger();
		AutoCloseable handle = SoulMateEvents.onCompanionSpawned(v -> calls.incrementAndGet());
		SoulMateEvents.fireCompanionSpawned(null);
		assertEquals(1, calls.get());
		handle.close();
		SoulMateEvents.fireCompanionSpawned(null);
		assertEquals(1, calls.get());
	}
}
