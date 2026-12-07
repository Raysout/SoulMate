package com.soulmate.api.mind;

/**
 * Persistent cumulative statistics of shared history between owner and companion.
 */
public record LongTermStats(
		int daysTogether,
		int mobsKilledTogether,
		int timesRescuedOwner,
		int blocksMinedTogether,
		int tasksCompleted,
		int explorationsCompleted) {

	public static final LongTermStats EMPTY = new LongTermStats(0, 0, 0, 0, 0, 0);

	public LongTermStats {
		daysTogether = Math.max(0, daysTogether);
		mobsKilledTogether = Math.max(0, mobsKilledTogether);
		timesRescuedOwner = Math.max(0, timesRescuedOwner);
		blocksMinedTogether = Math.max(0, blocksMinedTogether);
		tasksCompleted = Math.max(0, tasksCompleted);
		explorationsCompleted = Math.max(0, explorationsCompleted);
	}

	public LongTermStats withDaysTogether(int value) {
		return new LongTermStats(value, mobsKilledTogether, timesRescuedOwner, blocksMinedTogether, tasksCompleted, explorationsCompleted);
	}

	public LongTermStats incrementMobsKilled() {
		return new LongTermStats(daysTogether, mobsKilledTogether + 1, timesRescuedOwner, blocksMinedTogether, tasksCompleted, explorationsCompleted);
	}

	public LongTermStats incrementRescues() {
		return new LongTermStats(daysTogether, mobsKilledTogether, timesRescuedOwner + 1, blocksMinedTogether, tasksCompleted, explorationsCompleted);
	}

	public LongTermStats incrementBlocksMined() {
		return new LongTermStats(daysTogether, mobsKilledTogether, timesRescuedOwner, blocksMinedTogether + 1, tasksCompleted, explorationsCompleted);
	}

	public LongTermStats incrementTasksCompleted() {
		return new LongTermStats(daysTogether, mobsKilledTogether, timesRescuedOwner, blocksMinedTogether, tasksCompleted + 1, explorationsCompleted);
	}

	public LongTermStats incrementExplorationsCompleted() {
		return new LongTermStats(daysTogether, mobsKilledTogether, timesRescuedOwner, blocksMinedTogether, tasksCompleted, explorationsCompleted + 1);
	}
}
