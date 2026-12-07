package com.soulmate.api.mind;

/**
 * Broad behavioral category of a {@link UtilityImpulse} used by {@link PersonalityProfile}
 * and {@code CompanionStance} to modulate autonomy cleanly without duplicating logic inside impulses.
 */
public enum ImpulseCategory {
	COMBAT,
	SOCIAL,
	EXPLORATION,
	COMFORT,
	PLAYFUL,
	SURVIVAL
}
