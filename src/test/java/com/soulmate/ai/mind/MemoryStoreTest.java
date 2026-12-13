package com.soulmate.ai.mind;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryStoreTest {
	private static final class StringModule implements MemoryModule {
		String value = "";

		StringModule() {}

		StringModule(String value) {
			this.value = value != null ? value : "";
		}

		@Override
		public boolean isEmpty() {
			return value.isEmpty();
		}

		@Override
		public String describeForDialogue() {
			return value;
		}
	}

	private static final Codec<StringModule> STRICT_CODEC = Codec.STRING
			.fieldOf("text")
			.xmap(StringModule::new, m -> m.value)
			.codec();

	@Test
	void decodeFailurePreservesRawPayloadAcrossSaves() {
		MemoryModuleType<StringModule> type = MemoryModuleType.of(
				SoulMateMod.id("test_preserve"), StringModule::new, STRICT_CODEC);
		String brokenRaw = "{\"legacy_field\":\"precious_data\"}";

		MemoryStore store = new MemoryStore();
		store.loadEncoded(Map.of(type.id().toString(), brokenRaw), List.of(type));

		StringModule fallback = store.get(type);
		assertTrue(fallback.isEmpty(), "Broken payload should fall back to empty runtime instance");

		// Re-encoding while runtime instance is still empty MUST preserve the raw payload
		Map<String, String> saved = store.encodeAll(false);
		assertEquals(brokenRaw, saved.get(type.id().toString()));
	}

	@Test
	void schemaVersionMigratesLegacyV0ToV1AndRoundTripsEnvelope() {
		MemoryModuleType<StringModule> v1Type = MemoryModuleType.of(
				SoulMateMod.id("test_migrated"), StringModule::new, STRICT_CODEC)
				.withSchemaVersion(1, (fromVersion, json) -> {
					if (fromVersion == 0 && json.isJsonObject()) {
						JsonObject obj = json.getAsJsonObject();
						if (obj.has("old_text")) {
							JsonObject migrated = new JsonObject();
							migrated.add("text", obj.get("old_text"));
							return migrated;
						}
					}
					return json;
				});

		MemoryStore store = new MemoryStore();
		store.loadEncoded(Map.of(v1Type.id().toString(), "{\"old_text\":\"migrated_ok\"}"), List.of(v1Type));
		assertEquals("migrated_ok", store.get(v1Type).value);

		Map<String, String> saved = store.encodeAll(false);
		String encoded = saved.get(v1Type.id().toString());
		assertTrue(encoded.contains("\"v\":1"), "Versioned envelope expected: " + encoded);

		MemoryStore reloaded = new MemoryStore();
		reloaded.loadEncoded(saved, List.of(v1Type));
		assertEquals("migrated_ok", reloaded.get(v1Type).value);
	}

	@Test
	void reentrantMemoryEventsQueueCleanlyWithoutRecursionOrInfiniteLoop() {
		MemoryStore store = new MemoryStore();
		List<String> seen = new ArrayList<>();
		AtomicInteger depth = new AtomicInteger();

		MemoryModuleType<MemoryModule> reentrantType = MemoryModuleType.ephemeral(
				SoulMateMod.id("test_reentrant"), () -> new MemoryModule() {
					@Override
					public void onMemoryEvent(MemoryEvent event) {
						seen.add(event.summary());
						if (depth.incrementAndGet() < 100) {
							store.onMemoryEvent(MemoryEvent.of(MemoryEventType.TASK_COMPLETED, "child_" + depth.get(), 1L, 1));
						}
					}
				});

		store.get(reentrantType);
		store.onMemoryEvent(MemoryEvent.of(MemoryEventType.TASK_COMPLETED, "root", 1L, 1));

		assertEquals("root", seen.getFirst());
		assertTrue(seen.size() <= 65, "Reentrancy cap must bound event fan-out, got " + seen.size());
	}
}
