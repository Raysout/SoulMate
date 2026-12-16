package com.soulmate.api.mind.home;

/**
 * Confirmation lifecycle for evidence-based Home discovery with 2-check hysteresis.
 */
public enum HomeConfirmationState {
	SEARCHING("searching"),
	CHECKING_1_OF_2("checking_1_of_2"),
	CONFIRMED("confirmed"),
	RELOCATING("relocating");

	private final String serializedName;

	HomeConfirmationState(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static HomeConfirmationState fromName(String name) {
		if (name == null) {
			return SEARCHING;
		}
		for (HomeConfirmationState s : values()) {
			if (s.serializedName.equalsIgnoreCase(name) || s.name().equalsIgnoreCase(name)) {
				return s;
			}
		}
		return SEARCHING;
	}
}
