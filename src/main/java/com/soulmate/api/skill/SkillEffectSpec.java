package com.soulmate.api.skill;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Data-driven reference to a registered {@link SkillEffectType} with a numeric magnitude.
 * Loaded from JSON datapacks at {@code data/<namespace>/soulmate/skills/*.json}.
 */
public record SkillEffectSpec(Identifier effectTypeId, double amount) {
	public SkillEffectSpec {
		Objects.requireNonNull(effectTypeId, "effectTypeId");
		if (!Double.isFinite(amount)) {
			throw new IllegalArgumentException("SkillEffectSpec amount must be finite");
		}
	}
}
