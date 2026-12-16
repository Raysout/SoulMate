package com.soulmate.api.skill;

/**
 * Canonical XP sources for companion progression (awarded from both companion actions and nearby co-op owner actions).
 */
public enum SkillXpSource {
	TASK_COMPLETED(35),
	REQUEST_COMPLETED(20),
	BLOCK_BROKEN(5),
	CROP_HARVESTED(8),
	OWNER_ASSISTED(15),
	OWNER_COOP_MINE(3),
	OWNER_COOP_KILL(12);

	private final int defaultXp;

	SkillXpSource(int defaultXp) {
		this.defaultXp = defaultXp;
	}

	public int defaultXp() {
		return defaultXp;
	}
}
