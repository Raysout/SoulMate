package com.soulmate.api.mind.reaction;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Immutable data-driven definition for an environment or player-action reaction rule.
 */
public record ReactionRuleDefinition(
		Identifier id,
		ReactionDomain domain,
		String category,
		String triggerKey,
		int priority,
		int cooldownTicks,
		float chance,
		String gesture,
		String voiceEvent,
		String thoughtKey,
		String emotionKey,
		float emotionDelta,
		String requiredAxis,
		float minAxisValue) {

	public ReactionRuleDefinition {
		Objects.requireNonNull(id, "id");
		domain = domain != null ? domain : ReactionDomain.ENVIRONMENT;
		category = category != null && !category.isBlank() ? category : "general";
		triggerKey = triggerKey != null ? triggerKey : "";
		cooldownTicks = Math.max(40, cooldownTicks);
		chance = Float.isFinite(chance) ? Math.clamp(chance, 0.01f, 1.0f) : 0.65f;
		gesture = gesture != null ? gesture : "NONE";
		voiceEvent = voiceEvent != null ? voiceEvent : "";
		thoughtKey = thoughtKey != null && !thoughtKey.isBlank()
				? thoughtKey
				: "reaction." + id.getNamespace() + "." + id.getPath();
		emotionKey = emotionKey != null ? emotionKey : "";
		emotionDelta = Float.isFinite(emotionDelta) ? Math.clamp(emotionDelta, -0.5f, 0.5f) : 0.0f;
		requiredAxis = requiredAxis != null ? requiredAxis : "";
		minAxisValue = Float.isFinite(minAxisValue) ? Math.clamp(minAxisValue, -1.0f, 1.0f) : -1.0f;
	}
}
