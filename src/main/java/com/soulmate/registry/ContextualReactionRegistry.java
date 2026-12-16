package com.soulmate.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.soulmate.api.mind.reaction.ReactionDomain;
import com.soulmate.api.mind.reaction.ReactionRuleDefinition;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Data-driven registry for environment (107+) or player-action (76+) companion reaction rules.
 */
public final class ContextualReactionRegistry {
	private final ReactionDomain domain;
	private final Map<Identifier, ReactionRuleDefinition> staticRules = new ConcurrentHashMap<>();
	private final Map<Identifier, ReactionRuleDefinition> datapackRules = new ConcurrentHashMap<>();

	public ContextualReactionRegistry(ReactionDomain domain) {
		this.domain = Objects.requireNonNull(domain, "domain");
	}

	public ReactionDomain domain() {
		return domain;
	}

	public void registerStatic(ReactionRuleDefinition rule) {
		Objects.requireNonNull(rule, "rule");
		staticRules.put(rule.id(), rule);
	}

	public void registerStaticAll(List<ReactionRuleDefinition> rules) {
		if (rules != null) {
			for (ReactionRuleDefinition r : rules) {
				registerStatic(r);
			}
		}
	}

	public void replaceDatapackRules(Map<Identifier, ReactionRuleDefinition> loaded) {
		datapackRules.clear();
		if (loaded != null) {
			datapackRules.putAll(loaded);
		}
	}

	public Optional<ReactionRuleDefinition> get(Identifier id) {
		if (id == null) {
			return Optional.empty();
		}
		ReactionRuleDefinition dp = datapackRules.get(id);
		return Optional.ofNullable(dp != null ? dp : staticRules.get(id));
	}

	public List<ReactionRuleDefinition> allOrdered() {
		Map<Identifier, ReactionRuleDefinition> merged = new LinkedHashMap<>(staticRules);
		merged.putAll(datapackRules);
		List<ReactionRuleDefinition> out = new ArrayList<>(merged.values());
		out.sort(Comparator.comparingInt(ReactionRuleDefinition::priority).reversed()
				.thenComparing(r -> r.id().toString()));
		return List.copyOf(out);
	}

	public List<ReactionRuleDefinition> matchingTrigger(String triggerKey) {
		if (triggerKey == null || triggerKey.isBlank()) {
			return List.of();
		}
		List<ReactionRuleDefinition> matches = new ArrayList<>();
		for (ReactionRuleDefinition r : allOrdered()) {
			if (triggerKey.equalsIgnoreCase(r.triggerKey())) {
				matches.add(r);
			}
		}
		return matches;
	}

	public int size() {
		return allOrdered().size();
	}

	/**
	 * Parses a pack JSON file containing {@code { "category": "...", "reactions": [ ... ] }}.
	 */
	public static List<ReactionRuleDefinition> parsePackJson(String namespace, ReactionDomain domain, JsonObject root) {
		if (root == null || !root.has("reactions") || !root.get("reactions").isJsonArray()) {
			return List.of();
		}
		String defaultCategory = root.has("category") ? root.get("category").getAsString() : "general";
		JsonArray arr = root.getAsJsonArray("reactions");
		List<ReactionRuleDefinition> out = new ArrayList<>(arr.size());
		for (JsonElement el : arr) {
			if (!el.isJsonObject()) {
				continue;
			}
			JsonObject o = el.getAsJsonObject();
			if (!o.has("id") || !o.has("trigger")) {
				continue;
			}
			String rawId = o.get("id").getAsString();
			Identifier id = rawId.contains(":")
					? Identifier.tryParse(rawId)
					: Identifier.fromNamespaceAndPath(namespace, rawId);
			if (id == null) {
				continue;
			}
			String cat = o.has("category") ? o.get("category").getAsString() : defaultCategory;
			String trigger = o.get("trigger").getAsString();
			int priority = o.has("priority") ? o.get("priority").getAsInt() : 50;
			int cooldown = o.has("cooldownTicks") ? o.get("cooldownTicks").getAsInt() : 600;
			float chance = o.has("chance") ? o.get("chance").getAsFloat() : 0.65f;
			String gesture = o.has("gesture") ? o.get("gesture").getAsString() : "NONE";
			String voice = o.has("voice") ? o.get("voice").getAsString() : "";
			String thought = o.has("thoughtKey") ? o.get("thoughtKey").getAsString()
					: "reaction." + id.getNamespace() + "." + id.getPath();
			String emo = o.has("emotion") ? o.get("emotion").getAsString() : "";
			float emoDelta = o.has("emotionDelta") ? o.get("emotionDelta").getAsFloat() : 0.0f;
			String reqAxis = o.has("requiredAxis") ? o.get("requiredAxis").getAsString() : "";
			float minAxis = o.has("minAxisValue") ? o.get("minAxisValue").getAsFloat() : -1.0f;
			out.add(new ReactionRuleDefinition(
					id, domain, cat, trigger, priority, cooldown, chance,
					gesture, voice, thought, emo, emoDelta, reqAxis, minAxis));
		}
		return List.copyOf(out);
	}
}
