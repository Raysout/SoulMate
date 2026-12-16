package com.soulmate.registry;

import com.soulmate.api.skill.SkillEffectSpec;
import com.soulmate.api.skill.SkillEffectType;
import com.soulmate.api.skill.SkillModifierAccumulator;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.api.skill.SkillNodeDefinition;
import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Registry of pluggable {@link SkillEffectType} handlers.
 * Computes aggregated {@link SkillModifierQuery} snapshots from unlocked {@link SkillNodeDefinition}s.
 */
public final class SkillEffectRegistry {
	private final Map<Identifier, SkillEffectType> byId = new LinkedHashMap<>();

	public void register(SkillEffectType effectType) {
		Objects.requireNonNull(effectType, "effectType");
		Objects.requireNonNull(effectType.id(), "effectType.id");
		if (byId.containsKey(effectType.id())) {
			throw new IllegalArgumentException("Duplicate SkillEffectType: " + effectType.id());
		}
		byId.put(effectType.id(), effectType);
	}

	public Optional<SkillEffectType> get(Identifier id) {
		return Optional.ofNullable(byId.get(id));
	}

	public Collection<SkillEffectType> all() {
		return Collections.unmodifiableCollection(byId.values());
	}

	public int size() {
		return byId.size();
	}

	public SkillModifierQuery computeModifiers(Set<Identifier> unlockedSkillIds, SkillRegistry skillRegistry) {
		if (unlockedSkillIds == null || unlockedSkillIds.isEmpty() || skillRegistry == null) {
			return SkillModifierQuery.IDENTITY;
		}
		SkillModifierAccumulator acc = new SkillModifierAccumulator();
		boolean anyApplied = false;
		for (Identifier skillId : unlockedSkillIds) {
			Optional<SkillNodeDefinition> nodeOpt = skillRegistry.get(skillId);
			if (nodeOpt.isEmpty()) {
				continue;
			}
			for (SkillEffectSpec spec : nodeOpt.get().effects()) {
				SkillEffectType handler = byId.get(spec.effectTypeId());
				if (handler != null) {
					handler.apply(spec.amount(), acc);
					anyApplied = true;
				}
			}
		}
		return anyApplied ? acc.build() : SkillModifierQuery.IDENTITY;
	}
}
