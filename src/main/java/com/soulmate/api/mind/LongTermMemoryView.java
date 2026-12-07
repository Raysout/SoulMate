package com.soulmate.api.mind;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent long-term cognitive history: milestones, shared survival statistics, owner preferences,
 * and remembered owner pet UUIDs (protected from friendly fire).
 */
public interface LongTermMemoryView {
	boolean recordMilestone(String key, String detail, long gameTime);

	boolean hasMilestone(String key);

	List<MilestoneRecord> milestones();

	LongTermStats stats();

	void recordMobKill(long gameTime);

	void recordOwnerRescue(long gameTime, String detail);

	void recordBlockMined(String blockId, long gameTime);

	void recordTaskCompleted(String taskId, long gameTime);

	void recordExplorationSuccess(String target, long gameTime);

	void observeDayCount(long currentDayIndex, long gameTime);

	Optional<String> favoredFoodId();

	void observeFavoredFood(String itemId);

	void rememberOwnerPet(UUID petUuid);

	boolean isRememberedOwnerPet(UUID entityUuid);

	Set<UUID> rememberedOwnerPets();

	String compactSummary(int maxMilestones);
}
