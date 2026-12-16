package com.soulmate.api.mind.progression;

import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * Data-driven definition of one of the companion's world-interaction life branches
 * (e.g. lumberjack, miner, gardener, builder, hunter, explorer, protector, homemaker).
 */
public record LifeBranchDefinition(
		Identifier id,
		String iconItemId,
		int maxLevel,
		int baseXp,
		double xpGrowth,
		int order,
		List<String> sampleActions) {

	public static final Identifier LUMBERJACK = Identifier.fromNamespaceAndPath("soulmate", "lumberjack");
	public static final Identifier MINER = Identifier.fromNamespaceAndPath("soulmate", "miner");
	public static final Identifier GARDENER = Identifier.fromNamespaceAndPath("soulmate", "gardener");
	public static final Identifier BUILDER = Identifier.fromNamespaceAndPath("soulmate", "builder");
	public static final Identifier HUNTER = Identifier.fromNamespaceAndPath("soulmate", "hunter");
	public static final Identifier EXPLORER = Identifier.fromNamespaceAndPath("soulmate", "explorer");
	public static final Identifier PROTECTOR = Identifier.fromNamespaceAndPath("soulmate", "protector");
	public static final Identifier HOMEMAKER = Identifier.fromNamespaceAndPath("soulmate", "homemaker");

	public LifeBranchDefinition {
		Objects.requireNonNull(id, "id");
		iconItemId = iconItemId != null && !iconItemId.isBlank() ? iconItemId : "minecraft:book";
		maxLevel = Math.clamp(maxLevel, 1, 20);
		baseXp = Math.clamp(baseXp, 5, 10000);
		xpGrowth = Double.isFinite(xpGrowth) ? Math.clamp(xpGrowth, 1.0, 5.0) : 1.5;
		sampleActions = sampleActions != null ? List.copyOf(sampleActions) : List.of();
	}

	/**
	 * XP required to advance from {@code currentLevel} to {@code currentLevel + 1}.
	 * Returns 0 when already at {@link #maxLevel()}.
	 */
	public float xpRequiredForNext(int currentLevel) {
		if (currentLevel >= maxLevel) {
			return 0.0f;
		}
		int clamped = Math.max(0, currentLevel);
		return (float) Math.round(baseXp * Math.pow(xpGrowth, clamped));
	}

	public String translationKey() {
		return "branch." + id.getNamespace() + "." + id.getPath() + ".name";
	}

	public String descriptionKey() {
		return "branch." + id.getNamespace() + "." + id.getPath() + ".desc";
	}
}
