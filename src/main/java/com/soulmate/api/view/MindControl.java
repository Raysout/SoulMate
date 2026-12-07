package com.soulmate.api.view;

import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.WorldSituation;

import java.util.List;
import java.util.Optional;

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
