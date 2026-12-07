package com.soulmate.api.mind;

import java.util.List;
import java.util.Optional;

/**
 * Read/write surface for the companion's bounded episodic memory.
 * Shared by utility impulses, future world/social reactions, and future LLM dialogue builders.
 */
public interface EpisodicMemoryView {
	void record(MemoryEvent event);

	List<MemoryEvent> recent(int limit);

	Optional<MemoryEvent> latestOfType(MemoryEventType type);

	boolean hasRecent(MemoryEventType type, long withinTicks, long nowGameTime);

	int size();
}
