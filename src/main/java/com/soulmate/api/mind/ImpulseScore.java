package com.soulmate.api.mind;

/**
 * Utility evaluation result returned by a {@link UtilityImpulse}.
 * Scores are clamped to {@code [0.0, 1.0]}; {@link #NONE} means the impulse does not want to run.
 */
public record ImpulseScore(
		double score,
		int minCommitTicks,
		int cooldownTicks,
		String reason) {

	public static final ImpulseScore NONE = new ImpulseScore(0.0, 0, 0, "inactive");

	public ImpulseScore {
		score = Double.isFinite(score) ? Math.max(0.0, Math.min(1.0, score)) : 0.0;
		minCommitTicks = Math.max(0, minCommitTicks);
		cooldownTicks = Math.max(0, cooldownTicks);
		reason = reason != null ? reason : "";
	}

	public static ImpulseScore of(double score, String reason) {
		return new ImpulseScore(score, 20, 0, reason);
	}

	public static ImpulseScore of(double score, int minCommitTicks, int cooldownTicks, String reason) {
		return new ImpulseScore(score, minCommitTicks, cooldownTicks, reason);
	}

	public boolean isEligible() {
		return score > 0.0;
	}
}
