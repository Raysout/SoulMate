package com.soulmate.api.mind;

/**
 * Persistent psychological state of the companion.
 * Pure Java record so rules, utility impulses, and unit tests stay engine-independent.
 *
 * <ul>
 *   <li>{@code mood}: {@code -1.0} (distressed) .. {@code 0.0} (neutral) .. {@code +1.0} (cheerful)</li>
 *   <li>{@code trust}: {@code 0.0} (stranger) .. {@code 100.0} (best friend)</li>
 *   <li>{@code energy}: {@code 0.0} (tired) .. {@code 1.0} (rested)</li>
 * </ul>
 */
public record MindState(float mood, float trust, float energy) {
	public static final MindState DEFAULT = new MindState(0.15f, 25.0f, 1.0f);

	public MindState {
		mood = clamp(mood, -1.0f, 1.0f);
		trust = clamp(trust, 0.0f, 100.0f);
		energy = clamp(energy, 0.0f, 1.0f);
	}

	public MindState withMoodDelta(float delta) {
		return new MindState(mood + delta, trust, energy);
	}

	public MindState withTrustDelta(float delta) {
		return new MindState(mood, trust + delta, energy);
	}

	public MindState withEnergyDelta(float delta) {
		return new MindState(mood, trust, energy + delta);
	}

	private static float clamp(float value, float min, float max) {
		return Math.max(min, Math.min(max, value));
	}
}
