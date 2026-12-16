package com.soulmate.api.skill;

/**
 * Mutable accumulator passed to {@link SkillEffectType#apply(double, SkillModifierAccumulator)} when recomputing
 * a companion's active {@link SkillModifierQuery}. Clamps final totals to safe gameplay bounds.
 */
public final class SkillModifierAccumulator {
	private float breakSpeedBonus = 0.0f;
	private double moveSpeedBonus = 0.0;
	private int scanRadiusBonus = 0;
	private int extraSafeDropHeight = 0;
	private float bonusDropChance = 0.0f;
	private float combatDamageBonus = 0.0f;

	public void addBreakSpeedBonus(double delta) {
		this.breakSpeedBonus += (float) delta;
	}

	public void addMoveSpeedBonus(double delta) {
		this.moveSpeedBonus += delta;
	}

	public void addScanRadiusBonus(int delta) {
		this.scanRadiusBonus += delta;
	}

	public void addExtraSafeDropHeight(int delta) {
		this.extraSafeDropHeight += delta;
	}

	public void addBonusDropChance(double delta) {
		this.bonusDropChance += (float) delta;
	}

	public void addCombatDamageBonus(double delta) {
		this.combatDamageBonus += (float) delta;
	}

	public SkillModifierQuery build() {
		final float breakMult = Math.max(0.5f, Math.min(3.0f, 1.0f + breakSpeedBonus));
		final double moveMult = Math.max(0.8, Math.min(1.45, 1.0 + moveSpeedBonus));
		final int scanBonus = Math.max(0, Math.min(16, scanRadiusBonus));
		final int dropBonus = Math.max(0, Math.min(6, extraSafeDropHeight));
		final float bonusDrop = Math.max(0.0f, Math.min(0.75f, bonusDropChance));
		final float combatMult = Math.max(0.5f, Math.min(2.5f, 1.0f + combatDamageBonus));
		return new Snapshot(breakMult, moveMult, scanBonus, dropBonus, bonusDrop, combatMult);
	}

	private record Snapshot(
			float breakSpeedMultiplier,
			double moveSpeedMultiplier,
			int scanRadiusBonus,
			int extraSafeDropHeight,
			float bonusDropChance,
			float combatDamageMultiplier) implements SkillModifierQuery {
	}
}
