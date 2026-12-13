package com.soulmate.api.view;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.LongTermMemoryView;
import com.soulmate.api.mind.LongTermStats;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.MemoryQueryFacade;
import com.soulmate.api.mind.MemoryStoreView;
import com.soulmate.api.mind.MilestoneRecord;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.OwnerHeldCategory;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.SpatialMemoryView;
import com.soulmate.api.mind.WorldSituation;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Cognitive mind state, world situation snapshot, and episodic memory access surface.
 */
public interface MindControl {
	WorldSituation situation();

	void updateSituation(WorldSituation situation);

	MindState state();

	void adjustMood(float delta);

	void adjustTrust(float delta);

	void adjustEnergy(float delta);

	EpisodicMemoryView memory();

	default void recordMemory(MemoryEvent event) {
		memory().record(event);
	}

	default void reportUtilityDebug(String summary) {
		// Optional debug telemetry sink
	}

	default void consumeOwnerCrouchGreeting() {
		// Consumes a pending owner Shift-Shift greeting once handled by an impulse
	}

	default SpatialMemoryView spatialMemory() {
		return NOOP_SPATIAL;
	}

	default PersonalityProfile personality() {
		return PersonalityProfile.BALANCED;
	}

	default void driftPersonality(
			float dCuriosity, float dBravery, float dSociability, float dPlayfulness, float dCarefulness) {
	}

	default LongTermMemoryView longTermMemory() {
		return NOOP_LONG_TERM;
	}

	default MemoryStoreView memories() {
		return NOOP_MEMORIES;
	}

	default MemoryQueryFacade query() {
		return MemoryQueryFacade.EMPTY;
	}

	default long ownerAfkTicks() {
		return 0L;
	}

	default OwnerHeldCategory ownerHeldCategory() {
		return OwnerHeldCategory.NONE;
	}

	default void publishEvent(BrainEvent event) {
		// Optional micro-reaction bus sink
	}

	default CompanionStance stance() {
		return CompanionStance.FOLLOW;
	}

	default Optional<BlockPos3i> stayAnchor() {
		return Optional.empty();
	}

	default void setStance(CompanionStance stance) {
		// Optional behavioral stance mutator
	}

	SpatialMemoryView NOOP_SPATIAL = new SpatialMemoryView() {
		@Override public void rememberAnchor(PointOfInterest.Kind kind, BlockPos3i pos, long gameTime) { }
		@Override public Optional<BlockPos3i> homeAnchor() { return Optional.empty(); }
		@Override public Optional<BlockPos3i> anchorOf(PointOfInterest.Kind kind) { return Optional.empty(); }
		@Override public Map<PointOfInterest.Kind, BlockPos3i> snapshotAnchors() { return Map.of(); }
	};

	LongTermMemoryView NOOP_LONG_TERM = new LongTermMemoryView() {
		@Override public boolean recordMilestone(String key, String detail, long gameTime) { return false; }
		@Override public boolean hasMilestone(String key) { return false; }
		@Override public List<MilestoneRecord> milestones() { return List.of(); }
		@Override public LongTermStats stats() { return LongTermStats.EMPTY; }
		@Override public void recordMobKill(long gameTime) { }
		@Override public void recordOwnerRescue(long gameTime, String detail) { }
		@Override public void recordBlockMined(String blockId, long gameTime) { }
		@Override public void recordTaskCompleted(String taskId, long gameTime) { }
		@Override public void recordExplorationSuccess(String target, long gameTime) { }
		@Override public void observeDayCount(long currentDayIndex, long gameTime) { }
		@Override public Optional<String> favoredFoodId() { return Optional.empty(); }
		@Override public void observeFavoredFood(String itemId) { }
		@Override public void rememberOwnerPet(UUID petUuid) { }
		@Override public boolean isRememberedOwnerPet(UUID entityUuid) { return false; }
		@Override public Set<UUID> rememberedOwnerPets() { return Set.of(); }
		@Override public String compactSummary(int maxMilestones) { return "none"; }
	};

	MemoryStoreView NOOP_MEMORIES = new MemoryStoreView() {
		@Override public <T extends MemoryModule> T get(MemoryModuleType<T> type) { return type.factory().get(); }
		@Override public <T extends MemoryModule> Optional<T> peek(MemoryModuleType<T> type) { return Optional.empty(); }
		@Override public boolean has(MemoryModuleType<?> type) { return false; }
		@Override public void reset(MemoryModuleType<?> type) { }
		@Override public String compactSummary() { return ""; }
	};

	MindControl NOOP = new MindControl() {
		private final EpisodicMemoryView emptyMemory = new EpisodicMemoryView() {
			@Override
			public void record(MemoryEvent event) {
			}

			@Override
			public List<MemoryEvent> recent(int limit) {
				return List.of();
			}

			@Override
			public Optional<MemoryEvent> latestOfType(MemoryEventType type) {
				return Optional.empty();
			}

			@Override
			public boolean hasRecent(MemoryEventType type, long withinTicks, long nowGameTime) {
				return false;
			}

			@Override
			public int size() {
				return 0;
			}
		};

		@Override
		public WorldSituation situation() {
			return WorldSituation.EMPTY;
		}

		@Override
		public void updateSituation(WorldSituation situation) {
		}

		@Override
		public MindState state() {
			return MindState.DEFAULT;
		}

		@Override
		public void adjustMood(float delta) {
		}

		@Override
		public void adjustTrust(float delta) {
		}

		@Override
		public void adjustEnergy(float delta) {
		}

		@Override
		public EpisodicMemoryView memory() {
			return emptyMemory;
		}
	};
}
