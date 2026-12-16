package com.soulmate.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.soulmate.api.skill.SkillEffectSpec;
import com.soulmate.api.skill.SkillNodeDefinition;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Data-driven registry of {@link SkillNodeDefinition}s.
 * Combines static addon-registered skills with live-reloaded datapack JSON nodes
 * ({@code data/<namespace>/soulmate/skills/*.json}), where datapacks can add new nodes or override existing ones.
 */
public final class SkillRegistry {
	private final Map<Identifier, SkillNodeDefinition> staticNodes = new LinkedHashMap<>();
	private volatile Map<Identifier, SkillNodeDefinition> effectiveNodes = Map.of();
	private volatile List<SkillNodeDefinition> sortedCache = List.of();
	private final AtomicInteger revision = new AtomicInteger(1);

	public int revision() {
		return revision.get();
	}

	public synchronized void registerStatic(SkillNodeDefinition node) {
		Objects.requireNonNull(node, "node");
		staticNodes.put(node.id(), node);
		rebuildEffective(Map.of());
	}

	public synchronized void replaceDatapackSkills(Map<Identifier, SkillNodeDefinition> datapackNodes) {
		rebuildEffective(datapackNodes == null ? Map.of() : datapackNodes);
	}

	private void rebuildEffective(Map<Identifier, SkillNodeDefinition> datapackNodes) {
		Map<Identifier, SkillNodeDefinition> merged = new LinkedHashMap<>(staticNodes);
		merged.putAll(datapackNodes);
		List<SkillNodeDefinition> sorted = new ArrayList<>(merged.values());
		sorted.sort(Comparator.comparing((SkillNodeDefinition n) -> n.branch().toString())
				.thenComparingInt(SkillNodeDefinition::tier)
				.thenComparing(n -> n.id().toString()));
		this.effectiveNodes = Collections.unmodifiableMap(merged);
		this.sortedCache = List.copyOf(sorted);
		this.revision.incrementAndGet();
	}

	public Optional<SkillNodeDefinition> get(Identifier id) {
		return Optional.ofNullable(effectiveNodes.get(id));
	}

	public List<SkillNodeDefinition> allSorted() {
		return sortedCache;
	}

	public int size() {
		return effectiveNodes.size();
	}

	public static Optional<SkillNodeDefinition> parseJson(Identifier id, JsonObject obj) {
		if (id == null || obj == null) {
			return Optional.empty();
		}
		Identifier branch = obj.has("branch") ? Identifier.tryParse(obj.get("branch").getAsString()) : null;
		if (branch == null) {
			return Optional.empty();
		}
		int tier = obj.has("tier") ? obj.get("tier").getAsInt() : 1;
		int cost = obj.has("cost") ? obj.get("cost").getAsInt() : 1;
		String icon = obj.has("icon") ? obj.get("icon").getAsString() : "minecraft:book";

		List<Identifier> prereqs = new ArrayList<>();
		if (obj.has("prerequisites") && obj.get("prerequisites").isJsonArray()) {
			JsonArray arr = obj.getAsJsonArray("prerequisites");
			for (JsonElement el : arr) {
				if (el.isJsonPrimitive()) {
					Identifier p = Identifier.tryParse(el.getAsString());
					if (p != null) {
						prereqs.add(p);
					}
				}
			}
		}

		List<SkillEffectSpec> effects = new ArrayList<>();
		if (obj.has("effects") && obj.get("effects").isJsonArray()) {
			JsonArray arr = obj.getAsJsonArray("effects");
			for (JsonElement el : arr) {
				if (el.isJsonObject()) {
					JsonObject effObj = el.getAsJsonObject();
					Identifier typeId = effObj.has("type") ? Identifier.tryParse(effObj.get("type").getAsString()) : null;
					double amount = effObj.has("amount") ? effObj.get("amount").getAsDouble() : 0.0;
					if (typeId != null && Double.isFinite(amount)) {
						effects.add(new SkillEffectSpec(typeId, amount));
					}
				}
			}
		}

		return Optional.of(new SkillNodeDefinition(id, branch, tier, cost, prereqs, icon, effects));
	}
}
