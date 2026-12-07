package com.soulmate.api.mind;

/**
 * Compact trait weights modulating {@link UtilityImpulse} scores by {@link ImpulseCategory}.
 * Pure Java record with safe {@code [0.5, 1.5]} bounds so traits shape personality gently without breaking priorities.
 */
public record PersonalityProfile(
		float curiosity,
		float bravery,
		float sociability,
		float playfulness,
		float carefulness) {

	public static final PersonalityProfile BALANCED = new PersonalityProfile(1.0f, 1.0f, 1.0f, 1.0f, 1.0f);
	public static final float ADAPTIVE_MIN = 0.65f;
	public static final float ADAPTIVE_MAX = 1.35f;

	public PersonalityProfile {
		curiosity = clamp(curiosity);
		bravery = clamp(bravery);
		sociability = clamp(sociability);
		playfulness = clamp(playfulness);
		carefulness = clamp(carefulness);
	}

	/**
	 * Applies gentle experience-driven drift clamped safely inside {@code [0.65, 1.35]}
	 * so companion personality evolves organically without ever breaking safety or order priorities.
	 */
	public PersonalityProfile drift(
			float dCuriosity, float dBravery, float dSociability, float dPlayfulness, float dCarefulness) {
		return new PersonalityProfile(
				driftAxis(curiosity, dCuriosity),
				driftAxis(bravery, dBravery),
				driftAxis(sociability, dSociability),
				driftAxis(playfulness, dPlayfulness),
				driftAxis(carefulness, dCarefulness));
	}

	private static float driftAxis(float current, float delta) {
		if (delta == 0.0f || !Float.isFinite(delta)) {
			return current;
		}
		float target = current + delta;
		if (delta > 0.0f) {
			return Math.min(Math.max(current, ADAPTIVE_MAX), target);
		}
		return Math.max(Math.min(current, ADAPTIVE_MIN), target);
	}

	public double multiplierFor(ImpulseCategory category, MindState mind) {
		if (category == null) {
			return 1.0;
		}
		double base = switch (category) {
			case COMBAT -> bravery;
			case SOCIAL -> sociability;
			case EXPLORATION -> curiosity * (0.85 + 0.30 * mind.energy());
			case COMFORT -> carefulness * (1.15 - 0.25 * mind.energy());
			case PLAYFUL -> playfulness * (0.80 + 0.35 * Math.max(0.0, mind.mood()));
			case SURVIVAL -> 1.0;
		};
		return Math.max(0.5, Math.min(1.5, base));
	}

	private static float clamp(float value) {
		return Math.max(0.5f, Math.min(1.5f, Float.isFinite(value) ? value : 1.0f));
	}
}
