package com.soulmate.api.skill;

import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * Immutable definition of a single node in the data-driven companion skill tree.
 * Can be loaded from datapacks ({@code data/<namespace>/soulmate/skills/*.json}) or registered via addons.
 */
public record SkillNodeDefinition(
		Identifier id,
		Identifier branch,
		int tier,
		int cost,
		List<Identifier> prerequisites,
		String iconItem,
		List<SkillEffectSpec> effects) {

	public SkillNodeDefinition {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(branch, "branch");
		tier = Math.max(1, Math.min(5, tier));
		cost = Math.max(1, Math.min(10, cost));
		prerequisites = prerequisites == null ? List.of() : List.copyOf(prerequisites);
		iconItem = (iconItem == null || iconItem.isBlank()) ? "minecraft:book" : iconItem.trim();
		effects = effects == null ? List.of() : List.copyOf(effects);
	}

	public String nameTranslationKey() {
		return "skill." + id.getNamespace() + "." + id.getPath() + ".name";
	}

	public String descTranslationKey() {
		return "skill." + id.getNamespace() + "." + id.getPath() + ".desc";
	}

	public String branchTranslationKey() {
		return "skill_branch." + branch.getNamespace() + "." + branch.getPath();
	}
}
