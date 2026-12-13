package com.soulmate.ai.mind;

import com.soulmate.api.mind.LongTermMemoryView;
import com.soulmate.api.mind.LongTermStats;
import com.soulmate.api.mind.MilestoneRecord;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Java persistent long-term relationship memory (Memory v2):
 * tracks up to 24 key milestones, cumulative survival statistics, owner favored food,
 * and remembered owner pet UUIDs (protected from bow friendly fire).
 */
public final class LongTermMemory implements LongTermMemoryView {
	public static final int MAX_MILESTONES = 24;
	public static final int MAX_REMEMBERED_PETS = 16;

	public record Snapshot(
			List<MilestoneRecord> milestones,
			LongTermStats stats,
			long lastObservedDayIndex,
			String favoredFoodId,
			List<UUID> ownerPets) {
		public static final Snapshot EMPTY = new Snapshot(List.of(), LongTermStats.EMPTY, -1L, "", List.of());
	}

	private final LinkedHashMap<String, MilestoneRecord> milestones = new LinkedHashMap<>();
	private LongTermStats stats = LongTermStats.EMPTY;
	private long lastObservedDayIndex = -1L;
	private String favoredFoodId = "";
	private final Map<String, Integer> foodObservations = new LinkedHashMap<>();
	private final LinkedHashSet<UUID> ownerPets = new LinkedHashSet<>();

	@Override
	public boolean recordMilestone(String key, String detail, long gameTime) {
		if (key == null || key.isBlank() || milestones.containsKey(key)) {
			return false;
		}
		while (milestones.size() >= MAX_MILESTONES) {
			String oldest = milestones.keySet().iterator().next();
			milestones.remove(oldest);
		}
		milestones.put(key, new MilestoneRecord(key, detail == null ? "" : detail, gameTime));
		return true;
	}

	@Override
	public boolean hasMilestone(String key) {
		return key != null && milestones.containsKey(key);
	}

	@Override
	public List<MilestoneRecord> milestones() {
		return milestones.isEmpty() ? List.of() : List.copyOf(milestones.values());
	}

	@Override
	public LongTermStats stats() {
		return stats;
	}

	@Override
	public void recordMobKill(long gameTime) {
		stats = stats.incrementMobsKilled();
		if (stats.mobsKilledTogether() == 1) {
			recordMilestone("first_mob_defeated", "First hostile defeated together", gameTime);
		} else if (stats.mobsKilledTogether() == 10) {
			recordMilestone("veteran_defender", "Defeated 10 hostiles together", gameTime);
		}
	}

	@Override
	public void recordOwnerRescue(long gameTime, String detail) {
		stats = stats.incrementRescues();
		if (stats.timesRescuedOwner() == 1) {
			recordMilestone("first_rescue", detail != null ? detail : "Rescued owner", gameTime);
		}
		if (detail != null && detail.contains("creeper")) {
			recordMilestone("first_creeper_save", "Deflected a swelling Creeper", gameTime);
		}
	}

	@Override
	public void recordBlockMined(String blockId, long gameTime) {
		stats = stats.incrementBlocksMined();
		if (blockId != null && blockId.contains("diamond_ore")) {
			recordMilestone("first_diamond", blockId, gameTime);
		}
	}

	@Override
	public void recordTaskCompleted(String taskId, long gameTime) {
		stats = stats.incrementTasksCompleted();
		if (stats.tasksCompleted() == 1) {
			recordMilestone("first_task_done", taskId != null ? taskId : "", gameTime);
		}
	}

	@Override
	public void recordExplorationSuccess(String target, long gameTime) {
		stats = stats.incrementExplorationsCompleted();
		if (stats.explorationsCompleted() == 1) {
			recordMilestone("first_exploration_find", target != null ? target : "", gameTime);
		}
	}

	@Override
	public void observeDayCount(long currentDayIndex, long gameTime) {
		if (currentDayIndex < 0L) {
			return;
		}
		if (lastObservedDayIndex < 0L) {
			lastObservedDayIndex = currentDayIndex;
			if (stats.daysTogether() == 0) {
				stats = stats.withDaysTogether(1);
			}
			recordMilestone("first_day", "Met owner on day " + currentDayIndex, gameTime);
			return;
		}
		if (currentDayIndex > lastObservedDayIndex) {
			long delta = Math.min(7L, currentDayIndex - lastObservedDayIndex);
			lastObservedDayIndex = currentDayIndex;
			stats = stats.withDaysTogether(stats.daysTogether() + (int) delta);
		}
	}

	@Override
	public Optional<String> favoredFoodId() {
		return favoredFoodId.isBlank() ? Optional.empty() : Optional.of(favoredFoodId);
	}

	@Override
	public void observeFavoredFood(String itemId) {
		if (itemId == null || itemId.isBlank()) {
			return;
		}
		int count = foodObservations.merge(itemId, 1, Integer::sum);
		int currentBest = favoredFoodId.isBlank() ? 0 : foodObservations.getOrDefault(favoredFoodId, 1);
		if (favoredFoodId.isBlank() || count >= currentBest) {
			favoredFoodId = itemId;
		}
	}

	@Override
	public void rememberOwnerPet(UUID petUuid) {
		if (petUuid == null || ownerPets.contains(petUuid)) {
			return;
		}
		while (ownerPets.size() >= MAX_REMEMBERED_PETS) {
			UUID oldest = ownerPets.iterator().next();
			ownerPets.remove(oldest);
		}
		ownerPets.add(petUuid);
	}

	@Override
	public boolean isRememberedOwnerPet(UUID entityUuid) {
		return entityUuid != null && ownerPets.contains(entityUuid);
	}

	@Override
	public Set<UUID> rememberedOwnerPets() {
		return ownerPets.isEmpty() ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(ownerPets));
	}

	@Override
	public String compactSummary(int maxMilestones) {
		StringBuilder sb = new StringBuilder();
		sb.append("days=").append(stats.daysTogether())
				.append(", kills=").append(stats.mobsKilledTogether())
				.append(", tasks=").append(stats.tasksCompleted())
				.append(", mined=").append(stats.blocksMinedTogether())
				.append(", explores=").append(stats.explorationsCompleted());
		if (!favoredFoodId.isBlank()) {
			sb.append(", favFood=").append(favoredFoodId);
		}
		if (!milestones.isEmpty() && maxMilestones > 0) {
			sb.append(", milestones=[");
			int shown = 0;
			List<MilestoneRecord> list = new ArrayList<>(milestones.values());
			for (int i = Math.max(0, list.size() - maxMilestones); i < list.size(); i++) {
				if (shown > 0) {
					sb.append(", ");
				}
				sb.append(list.get(i).key());
				shown++;
			}
			sb.append(']');
		}
		return sb.toString();
	}

	public Snapshot snapshot() {
		return new Snapshot(
				milestones(),
				stats,
				lastObservedDayIndex,
				favoredFoodId,
				ownerPets.isEmpty() ? List.of() : List.copyOf(ownerPets));
	}

	public void applySnapshot(Snapshot snap) {
		milestones.clear();
		ownerPets.clear();
		foodObservations.clear();
		if (snap == null) {
			this.stats = LongTermStats.EMPTY;
			this.lastObservedDayIndex = -1L;
			this.favoredFoodId = "";
			return;
		}
		if (snap.milestones() != null) {
			for (MilestoneRecord m : snap.milestones()) {
				if (m != null && milestones.size() < MAX_MILESTONES) {
					milestones.putIfAbsent(m.key(), m);
				}
			}
		}
		this.stats = snap.stats() != null ? snap.stats() : LongTermStats.EMPTY;
		this.lastObservedDayIndex = snap.lastObservedDayIndex();
		this.favoredFoodId = snap.favoredFoodId() != null ? snap.favoredFoodId() : "";
		if (!this.favoredFoodId.isBlank()) {
			this.foodObservations.put(this.favoredFoodId, 2);
		}
		if (snap.ownerPets() != null) {
			for (UUID id : snap.ownerPets()) {
				rememberOwnerPet(id);
			}
		}
	}
}
