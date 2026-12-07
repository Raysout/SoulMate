package com.soulmate.api.mind;

/**
 * Pure-Java snapshot of a companion's hunger and saturation vitals (mirrors Minecraft's 0..20 food scale).
 */
public record CompanionVitals(int foodLevel, float saturation, float exhaustion) {
	public static final int MAX_FOOD = 20;
	public static final float EXHAUSTION_THRESHOLD = 4.0f;
	public static final CompanionVitals DEFAULT = new CompanionVitals(MAX_FOOD, 5.0f, 0.0f);

	public CompanionVitals {
		foodLevel = Math.max(0, Math.min(MAX_FOOD, foodLevel));
		saturation = Float.isFinite(saturation) ? Math.max(0.0f, Math.min(foodLevel, saturation)) : 0.0f;
		exhaustion = Float.isFinite(exhaustion) ? Math.max(0.0f, Math.min(40.0f, exhaustion)) : 0.0f;
	}

	public CompanionVitals withExhaustion(float delta) {
		if (!Float.isFinite(delta) || delta <= 0.0f) {
			return this;
		}
		int food = this.foodLevel;
		float sat = this.saturation;
		float exh = this.exhaustion + delta;
		while (exh >= EXHAUSTION_THRESHOLD) {
			exh -= EXHAUSTION_THRESHOLD;
			if (sat > 0.0f) {
				sat = Math.max(0.0f, sat - 1.0f);
			} else if (food > 0) {
				food--;
			}
		}
		return new CompanionVitals(food, sat, exh);
	}

	public CompanionVitals withConsumedFood(int nutrition, float saturationGain) {
		int nextFood = Math.min(MAX_FOOD, this.foodLevel + Math.max(1, nutrition));
		float nextSat = Math.min(nextFood, this.saturation + Math.max(0.0f, saturationGain));
		return new CompanionVitals(nextFood, nextSat, this.exhaustion);
	}

	public boolean isHungry() {
		return foodLevel <= 14;
	}

	public boolean isVeryHungry() {
		return foodLevel <= 6;
	}

	public boolean isStarving() {
		return foodLevel <= 4;
	}

	public boolean canRegenerateHealth() {
		return foodLevel >= 18;
	}
}
