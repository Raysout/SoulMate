package com.soulmate.ai.mind;

import com.mojang.serialization.Codec;
import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.LongTermMemoryView;
import com.soulmate.api.mind.MemoryConsolidationContext;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MemoryFact;
import com.soulmate.api.mind.MemoryFactQuery;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.MemoryStoreView;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.SpatialMemoryView;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.network.PlayCompanionVoiceS2CPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.MemoryConsolidatorRegistry;
import com.soulmate.registry.VoicePackRegistry;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class Stage5MemoryV3AndFixesTest {

	@Test
	void memoryStoreHydratesLazyModulesForSummaryAndEvictsNonRespawnPersistent() {
		MemoryModuleType<SimpleTrackedModule> noRespawnType = new MemoryModuleType<>(
				SoulMateMod.id("test_no_respawn"),
				SimpleTrackedModule::new,
				Codec.STRING.xmap(SimpleTrackedModule::new, m -> m.value),
				false,
				false);

		MemoryStore initial = new MemoryStore();
		initial.get(WaypointMemory.TYPE).rememberWaypoint("home", new BlockPos3i(10, 64, 20), 100L);
		initial.get(noRespawnType).setValue("ephemeral_across_death");
		Map<String, String> saved = initial.encodeAll(false);

		// Reload without calling get(WaypointMemory.TYPE) or get(noRespawnType)
		MemoryStore reloaded = new MemoryStore();
		List<MemoryModuleType<?>> known = List.of(WaypointMemory.TYPE, noRespawnType);
		reloaded.loadEncoded(saved, known);

		// Respawn encode MUST evict uninstantiated noRespawnType from preservedRawData
		Map<String, String> respawnSaved = reloaded.encodeAll(true);
		assertTrue(respawnSaved.containsKey(WaypointMemory.ID.toString()));
		assertFalse(respawnSaved.containsKey(noRespawnType.id().toString()));

		// compactSummary() MUST lazily hydrate WaypointMemory even if get() was never called
		MemoryStore reloaded2 = new MemoryStore();
		reloaded2.loadEncoded(saved, known);
		String summary = reloaded2.compactSummary();
		assertTrue(summary.contains("home"), "Lazy WaypointMemory should appear in compactSummary: " + summary);
	}

	@Test
	void memoryStoreCachesCleanEncodedModulesUsingConsumeDirty() {
		AtomicInteger encodeCalls = new AtomicInteger();
		Codec<SimpleTrackedModule> countingCodec = Codec.STRING.xmap(
				SimpleTrackedModule::new,
				m -> {
					encodeCalls.incrementAndGet();
					return m.value;
				});
		MemoryModuleType<SimpleTrackedModule> type = MemoryModuleType.of(
				SoulMateMod.id("test_dirty_cache"), SimpleTrackedModule::new, countingCodec);

		MemoryStore store = new MemoryStore();
		SimpleTrackedModule mod = store.get(type);
		mod.setValue("v1");

		store.encodeAll(false);
		assertEquals(1, encodeCalls.get());

		// Second encode without mutation should hit cache (0 extra codec encodes)
		store.encodeAll(false);
		assertEquals(1, encodeCalls.get());

		// Mutation marks dirty -> re-encodes
		mod.setValue("v2");
		Map<String, String> encoded = store.encodeAll(false);
		assertEquals(2, encodeCalls.get());
		assertTrue(encoded.get(type.id().toString()).contains("v2"));
	}

	@Test
	void waypointMemoryMigratesLegacyV0JsonAndRoutesLongDistanceGoals() {
		String legacyV0 = "{\"minecraft:overworld\":[{\"name\":\"bridge\",\"pos\":{\"x\":40,\"y\":64,\"z\":0},\"t\":50}]}";
		MemoryStore store = new MemoryStore();
		store.loadEncoded(Map.of(WaypointMemory.ID.toString(), legacyV0), List.of(WaypointMemory.TYPE));

		WaypointMemory wm = store.get(WaypointMemory.TYPE);
		assertTrue(wm.getWaypoint("bridge").isPresent());
		wm.rememberWaypoint("village", new BlockPos3i(80, 64, 0), 120L);
		wm.recordEdge("bridge", "village", 40.0);

		// Short distance (<= 32) returns empty
		assertTrue(WaypointGraphRouter.nextIntermediateWaypoint(
				wm, new BlockPos3i(0, 64, 0), new BlockPos3i(20, 64, 0)).isEmpty());

		// Long distance (> 32) routes via familiar bridge -> village corridor
		Optional<BlockPos3i> hop = WaypointGraphRouter.nextIntermediateWaypoint(
				wm, new BlockPos3i(0, 64, 0), new BlockPos3i(110, 64, 0));
		assertTrue(hop.isPresent());
		assertEquals(new BlockPos3i(40, 64, 0), hop.get());

		// Removing waypoint prunes incident edges
		assertTrue(wm.removeWaypoint("bridge"));
		assertTrue(wm.edgesInActiveDimension().isEmpty());
	}

	@Test
	void ownerPreferenceRelationshipAndSemanticFactsConsolidateIntoQueryFacade() {
		MemoryStore store = new MemoryStore();
		List<MemoryModuleType<?>> types = List.of(
				WaypointMemory.TYPE, OwnerPreferenceMemory.TYPE, RelationshipMemory.TYPE, SemanticFactMemory.TYPE);
		store.initEager(types);

		OwnerPreferenceMemory prefs = store.get(OwnerPreferenceMemory.TYPE);
		prefs.observeOwnerMeal("minecraft:cooked_beef");
		prefs.observeOwnerMeal("minecraft:cooked_beef");
		prefs.observeOwnerMeal("minecraft:bread");
		prefs.observeRole(OwnerPreferenceMemory.OwnerRole.MINER, 1.0);
		prefs.observePreferredStance(CompanionStance.ASSIST);
		prefs.observeCancelledTask("soulmate:mine_blocks");

		RelationshipMemory rel = store.get(RelationshipMemory.TYPE);
		rel.onMemoryEvent(new MemoryEvent(MemoryEventType.GREETED_OWNER, "wave", 10L, 1, null));
		rel.onMemoryEvent(new MemoryEvent(MemoryEventType.PROTECTED_OWNER, "zombie", 20L, 2, null));
		rel.rememberGift("minecraft:diamond_sword");

		SpatialMemory spatial = new SpatialMemory();
		spatial.rememberAnchor(PointOfInterest.Kind.BED, new BlockPos3i(12, 65, -4), 30L);
		spatial.rememberAnchor(PointOfInterest.Kind.NETHER_PORTAL, new BlockPos3i(32, 65, -4), 40L);

		LongTermMemory ltm = new LongTermMemory();
		EpisodicMemory episodic = new EpisodicMemory(16);

		MemoryConsolidatorRegistry consolidators = new MemoryConsolidatorRegistry();
		consolidators.register(new LandmarkConsolidator());
		consolidators.register(new SocialPreferenceConsolidator());

		MemoryConsolidationContext ctx = new MemoryConsolidationContext() {
			@Override public Reason reason() { return Reason.PERIODIC; }
			@Override public long gameTime() { return 200L; }
			@Override public String dimensionId() { return SpatialMemoryView.DEFAULT_DIMENSION; }
			@Override public MemoryStoreView memories() { return store; }
			@Override public EpisodicMemoryView episodic() { return episodic; }
			@Override public SpatialMemoryView spatial() { return spatial; }
			@Override public LongTermMemoryView longTerm() { return ltm; }
			@Override public MindState mindState() { return new MindState(0.8f, 92.0f, 0.9f); }
			@Override public PersonalityProfile personality() { return PersonalityProfile.BALANCED; }
			@Override public WorldSituation situation() { return WorldSituation.EMPTY; }
		};
		MemoryConsolidationPipeline.run(store, consolidators.all(), ctx);

		// Verify LandmarkConsolidator promoted anchors to WaypointMemory with edge
		WaypointMemory wm = store.get(WaypointMemory.TYPE);
		assertTrue(wm.getWaypoint("bed").isPresent());
		assertTrue(wm.getWaypoint("portal").isPresent());
		assertFalse(wm.edgesInActiveDimension().isEmpty());

		// Verify DefaultMemoryQueryFacade surfaces facts, favorite food, and bond tier
		DefaultMemoryQueryFacade query = new DefaultMemoryQueryFacade(
				store, ltm, () -> new MindState(0.8f, 92.0f, 0.9f));
		assertEquals(Optional.of("minecraft:cooked_beef"), query.favoriteOwnerFood());
		assertEquals(List.of("minecraft:cooked_beef", "minecraft:bread"), query.topOwnerFoods(2));
		assertEquals("PARTNER", query.bondTierName());
		rel.adjustGratitude(90.0f);
		assertEquals("BEST_FRIEND", query.bondTierName());

		List<MemoryFact> facts = query.topFacts(MemoryFactQuery.top(10, 200L));
		assertFalse(facts.isEmpty());
		assertTrue(facts.stream().anyMatch(f -> f.key().equals("owner_favorite_food")
				&& f.value().equals("minecraft:cooked_beef")));

		// Round-trip persistence of all 4 modules
		Map<String, String> encoded = store.encodeAll(false);
		MemoryStore restored = new MemoryStore();
		restored.loadEncoded(encoded, types);
		assertEquals(Optional.of("minecraft:cooked_beef"), restored.get(OwnerPreferenceMemory.TYPE).favoriteFood());
		assertEquals(1, restored.get(RelationshipMemory.TYPE).giftsReceived());
		assertTrue(restored.get(SemanticFactMemory.TYPE).getFact("owner_playstyle").isPresent());
	}

	@Test
	void semanticFactMemoryEvictsLowestSalienceBeyondCap() {
		SemanticFactMemory mem = new SemanticFactMemory();
		for (int i = 0; i < SemanticFactMemory.MAX_FACTS; i++) {
			mem.putFact("k" + i, "v" + i, i == 0 ? 0.1f : 0.8f, i);
		}
		assertEquals(SemanticFactMemory.MAX_FACTS, mem.size());
		mem.putFact("important_new", "val", 0.95f, 100L);
		assertEquals(SemanticFactMemory.MAX_FACTS, mem.size());
		assertTrue(mem.getFact("k0").isEmpty());
		assertTrue(mem.getFact("important_new").isPresent());
	}

	@Test
	void coreReactionRulesMatchExpectedEventsAndProtocolVersionUpdated() {
		var rules = CoreReactionRules.defaults();
		assertEquals(5, rules.size());
		BrainEvent hurt = BrainEvent.of(MemoryEventType.OWNER_HURT, "mob", 50L);
		assertTrue(rules.stream().anyMatch(r -> r.matches(hurt, WorldSituation.EMPTY)));
		assertTrue(SoulMateNetworking.PROTOCOL_VERSION >= 5);

		PlayCompanionVoiceS2CPayload voice = new PlayCompanionVoiceS2CPayload(
				SoulMateNetworking.PROTOCOL_VERSION, 42, SoulMateMod.id("voice_male_default"),
				VoiceEvent.GREETING, SoulMateMod.id("voice.male.greeting"));
		assertEquals(SoulMateNetworking.PROTOCOL_VERSION, voice.protocolVersion());

		VoicePackRegistry voiceReg = new VoicePackRegistry();
		voiceReg.registerOrReplace(new VoicePack(
				SoulMateMod.id("custom_test"), "Custom", SoulMateMod.id("male"), Map.of(), true));
		assertEquals(1, voiceReg.size());
		voiceReg.clearUserCustomPacks();
		assertEquals(0, voiceReg.size());
	}

	private static final class SimpleTrackedModule implements MemoryModule {
		String value = "";
		boolean dirty = false;

		SimpleTrackedModule() {
		}

		SimpleTrackedModule(String value) {
			this.value = value == null ? "" : value;
		}

		void setValue(String next) {
			this.value = next;
			this.dirty = true;
		}

		@Override
		public boolean consumeDirty() {
			boolean was = dirty;
			dirty = false;
			return was;
		}

		@Override
		public boolean isEmpty() {
			return value.isEmpty();
		}
	}
}
