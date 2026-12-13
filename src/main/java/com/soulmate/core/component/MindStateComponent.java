package com.soulmate.core.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.api.mind.MindState;

import java.util.Objects;

/**
 * Persistent component storing the companion's psychological state ({@link MindState}).
 * Saved in both {@code CompanionEntity} NBT and {@code CompanionRecord} so mood and trust survive reloads and respawns.
 */
public final class MindStateComponent {
	public static final Codec<MindState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.FLOAT.optionalFieldOf("mood", MindState.DEFAULT.mood()).forGetter(MindState::mood),
			Codec.FLOAT.optionalFieldOf("trust", MindState.DEFAULT.trust()).forGetter(MindState::trust),
			Codec.FLOAT.optionalFieldOf("energy", MindState.DEFAULT.energy()).forGetter(MindState::energy)
	).apply(instance, MindState::new));

	private MindState state = MindState.DEFAULT;

	public MindState snapshot() {
		return state;
	}

	public void apply(MindState updated) {
		this.state = Objects.requireNonNull(updated, "updated");
	}

	public void adjustMood(float delta) {
		this.state = this.state.withMoodDelta(delta);
	}

	public void adjustTrust(float delta) {
		this.state = this.state.withTrustDelta(delta);
	}

	public void adjustEnergy(float delta) {
		this.state = this.state.withEnergyDelta(delta);
	}

	/**
	 * Gently drifts mood back toward {@link MindState#DEFAULT}'s baseline (0.15f) over time.
	 */
	public void driftMoodTowardBaseline(float maxStep) {
		if (maxStep <= 0.0f) {
			return;
		}
		float baseline = MindState.DEFAULT.mood();
		float diff = baseline - this.state.mood();
		if (Math.abs(diff) <= 1e-4f) {
			return;
		}
		float delta = Math.abs(diff) <= maxStep ? diff : Math.copySign(maxStep, diff);
		this.state = this.state.withMoodDelta(delta);
	}
}
