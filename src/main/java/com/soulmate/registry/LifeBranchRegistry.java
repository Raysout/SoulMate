package com.soulmate.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registry of data-driven and addon-registered companion life branches (8 core branches + addon extensions).
 */
public final class LifeBranchRegistry {
	private final Map<Identifier, LifeBranchDefinition> staticBranches = new ConcurrentHashMap<>();
	private final Map<Identifier, LifeBranchDefinition> datapackBranches = new ConcurrentHashMap<>();
	private final AtomicInteger revision = new AtomicInteger(0);

	public void registerStatic(LifeBranchDefinition branch) {
		Objects.requireNonNull(branch, "branch");
		staticBranches.put(branch.id(), branch);
		revision.incrementAndGet();
	}

	public void replaceDatapackBranches(Map<Identifier, LifeBranchDefinition> loaded) {
		datapackBranches.clear();
		if (loaded != null) {
			datapackBranches.putAll(loaded);
		}
		revision.incrementAndGet();
	}

	public int revision() {
		return revision.get();
	}

	public Optional<LifeBranchDefinition> get(Identifier id) {
		if (id == null) {
			return Optional.empty();
		}
		LifeBranchDefinition dp = datapackBranches.get(id);
		return Optional.ofNullable(dp != null ? dp : staticBranches.get(id));
	}

	public List<LifeBranchDefinition> allOrdered() {
		Map<Identifier, LifeBranchDefinition> merged = new LinkedHashMap<>(staticBranches);
		merged.putAll(datapackBranches);
		List<LifeBranchDefinition> list = new ArrayList<>(merged.values());
		list.sort(Comparator.comparingInt(LifeBranchDefinition::order).thenComparing(b -> b.id().toString()));
		return List.copyOf(list);
	}

	public int size() {
		return allOrdered().size();
	}

	public static Optional<LifeBranchDefinition> parseJson(Identifier id, JsonObject obj) {
		if (id == null || obj == null) {
			return Optional.empty();
		}
		try {
			String icon = obj.has("icon") ? obj.get("icon").getAsString() : "minecraft:book";
			int maxLevel = obj.has("maxLevel") ? obj.get("maxLevel").getAsInt() : 5;
			int baseXp = obj.has("baseXp") ? obj.get("baseXp").getAsInt() : 40;
			double xpGrowth = obj.has("xpGrowth") ? obj.get("xpGrowth").getAsDouble() : 1.5;
			int order = obj.has("order") ? obj.get("order").getAsInt() : 100;
			List<String> actions = new ArrayList<>();
			if (obj.has("sampleActions") && obj.get("sampleActions").isJsonArray()) {
				JsonArray arr = obj.getAsJsonArray("sampleActions");
				for (JsonElement el : arr) {
					if (el.isJsonPrimitive()) {
						actions.add(el.getAsString());
					}
				}
			}
			return Optional.of(new LifeBranchDefinition(id, icon, maxLevel, baseXp, xpGrowth, order, actions));
		} catch (Exception ignored) {
			return Optional.empty();
		}
	}

	public static List<LifeBranchDefinition> builtinDefaults() {
		return List.of(
				new LifeBranchDefinition(LifeBranchDefinition.LUMBERJACK, "minecraft:iron_axe", 5, 40, 1.5, 10,
						List.of("chop_log", "plant_sapling")),
				new LifeBranchDefinition(LifeBranchDefinition.MINER, "minecraft:iron_pickaxe", 5, 50, 1.5, 20,
						List.of("mine_ore", "mine_stone")),
				new LifeBranchDefinition(LifeBranchDefinition.GARDENER, "minecraft:iron_hoe", 5, 40, 1.5, 30,
						List.of("harvest_crop", "plant_seed")),
				new LifeBranchDefinition(LifeBranchDefinition.BUILDER, "minecraft:bricks", 5, 45, 1.5, 40,
						List.of("place_block", "clear_site")),
				new LifeBranchDefinition(LifeBranchDefinition.HUNTER, "minecraft:bow", 5, 45, 1.5, 50,
						List.of("hunt_mob", "fish")),
				new LifeBranchDefinition(LifeBranchDefinition.EXPLORER, "minecraft:compass", 5, 50, 1.5, 60,
						List.of("discover_biome", "discover_structure")),
				new LifeBranchDefinition(LifeBranchDefinition.PROTECTOR, "minecraft:shield", 5, 50, 1.5, 70,
						List.of("fight_hostile", "defend_owner")),
				new LifeBranchDefinition(LifeBranchDefinition.HOMEMAKER, "minecraft:campfire", 5, 40, 1.5, 80,
						List.of("sort_chest", "smelt_item", "tend_home"))
		);
	}
}
