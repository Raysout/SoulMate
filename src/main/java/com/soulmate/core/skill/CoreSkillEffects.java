package com.soulmate.core.skill;

import com.soulmate.SoulMateMod;
import com.soulmate.api.skill.SkillEffectType;
import com.soulmate.api.skill.SkillModifierAccumulator;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Built-in {@link SkillEffectType} implementations registered via {@code SoulMateRegistries#registerSkillEffectType}.
 */
public final class CoreSkillEffects {
	public static final Identifier BREAK_SPEED = SoulMateMod.id("break_speed");
	public static final Identifier MOVE_SPEED = SoulMateMod.id("move_speed");
	public static final Identifier SCAN_RADIUS = SoulMateMod.id("scan_radius");
	public static final Identifier SAFE_DROP_HEIGHT = SoulMateMod.id("safe_drop_height");
	public static final Identifier BONUS_DROP_CHANCE = SoulMateMod.id("bonus_drop_chance");
	public static final Identifier COMBAT_DAMAGE = SoulMateMod.id("combat_damage");

	private CoreSkillEffects() {
	}

	public static List<SkillEffectType> defaults() {
		return List.of(
				of(BREAK_SPEED, (amt, acc) -> acc.addBreakSpeedBonus(amt)),
				of(MOVE_SPEED, (amt, acc) -> acc.addMoveSpeedBonus(amt)),
				of(SCAN_RADIUS, (amt, acc) -> acc.addScanRadiusBonus((int) Math.round(amt))),
				of(SAFE_DROP_HEIGHT, (amt, acc) -> acc.addExtraSafeDropHeight((int) Math.round(amt))),
				of(BONUS_DROP_CHANCE, (amt, acc) -> acc.addBonusDropChance(amt)),
				of(COMBAT_DAMAGE, (amt, acc) -> acc.addCombatDamageBonus(amt))
		);
	}

	private static SkillEffectType of(Identifier id, EffectApplier applier) {
		return new SkillEffectType() {
			@Override
			public Identifier id() {
				return id;
			}

			@Override
			public void apply(double amount, SkillModifierAccumulator accumulator) {
				applier.apply(amount, accumulator);
			}
		};
	}

	@FunctionalInterface
	private interface EffectApplier {
		void apply(double amount, SkillModifierAccumulator accumulator);
	}
}
