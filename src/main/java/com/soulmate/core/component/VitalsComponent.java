package com.soulmate.core.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.api.mind.CompanionVitals;

import java.util.Objects;

/**
 * Persistent component storing the companion's hunger, saturation, and exhaustion vitals.
 */
public final class VitalsComponent {
	public static final Codec<CompanionVitals> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.optionalFieldOf("food_level", CompanionVitals.DEFAULT.foodLevel()).forGetter(CompanionVitals::foodLevel),
			Codec.FLOAT.optionalFieldOf("saturation", CompanionVitals.DEFAULT.saturation()).forGetter(CompanionVitals::saturation),
			Codec.FLOAT.optionalFieldOf("exhaustion", CompanionVitals.DEFAULT.exhaustion()).forGetter(CompanionVitals::exhaustion)
	).apply(instance, CompanionVitals::new));

	private CompanionVitals vitals = CompanionVitals.DEFAULT;

	public CompanionVitals snapshot() {
		return vitals;
	}

	public void apply(CompanionVitals updated) {
		this.vitals = Objects.requireNonNull(updated, "updated");
	}

	public void addExhaustion(float delta) {
		this.vitals = this.vitals.withExhaustion(delta);
	}

	public void consumeFood(int nutrition, float saturationGain) {
		this.vitals = this.vitals.withConsumedFood(nutrition, saturationGain);
	}
}
