package com.soulmate.api.skill;

import net.minecraft.resources.Identifier;

/**
 * Pluggable skill effect handler registered in {@code SkillEffectRegistry}.
 * Allows addons and core modules to define new data-driven skill modifiers without editing {@code SkillComponent}.
 */
public interface SkillEffectType {
	Identifier id();

	void apply(double amount, SkillModifierAccumulator accumulator);
}
