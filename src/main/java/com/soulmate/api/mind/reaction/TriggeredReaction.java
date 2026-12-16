package com.soulmate.api.mind.reaction;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Record of a reaction that passed {@code ReactionArbiter} anti-spam and gating checks.
 */
public record TriggeredReaction(
		Identifier ruleId,
		ReactionDomain domain,
		String category,
		String thoughtKey,
		String gesture,
		String voiceEvent,
		String emotionKey,
		float emotionDelta,
		long gameTime) {

	public TriggeredReaction {
		Objects.requireNonNull(ruleId, "ruleId");
		domain = domain != null ? domain : ReactionDomain.ENVIRONMENT;
		category = category != null ? category : "general";
		thoughtKey = thoughtKey != null ? thoughtKey : "";
		gesture = gesture != null ? gesture : "NONE";
		voiceEvent = voiceEvent != null ? voiceEvent : "";
		emotionKey = emotionKey != null ? emotionKey : "";
	}
}
