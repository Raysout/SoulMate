package com.soulmate.api.mind;

public interface MemoryConsolidationContext {
	enum Reason {
		PERIODIC,
		SLEEP,
		TASK_COMPLETED,
		COMPANION_DIED
	}

	Reason reason();

	long gameTime();

	String dimensionId();

	MemoryStoreView memories();

	EpisodicMemoryView episodic();

	SpatialMemoryView spatial();

	LongTermMemoryView longTerm();

	MindState mindState();

	PersonalityProfile personality();

	WorldSituation situation();
}
