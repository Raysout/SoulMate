package com.soulmate.api.skill;

/**
 * Pure-Java query contract for companion skill modifiers (Stage 5 extension seam).
 * Core brain services read multipliers through {@code CompanionBrain.skillModifiers()},
 * defaulting to {@link #IDENTITY} until skills unlock bonuses.
 */
public interface SkillModifierQuery {
	SkillModifierQuery IDENTITY = new SkillModifierQuery() {};

	default float breakSpeedMultiplier() {
		return 1.0f;
	}

	default double moveSpeedMultiplier() {
		return 1.0;
	}

	default int scanRadiusBonus() {
		return 0;
	}

	default int extraSafeDropHeight() {
		return 0;
	}

	default float bonusDropChance() {
		return 0.0f;
	}

	default float combatDamageMultiplier() {
		return 1.0f;
	}
}
