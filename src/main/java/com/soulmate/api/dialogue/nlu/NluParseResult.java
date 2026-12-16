package com.soulmate.api.dialogue.nlu;

import com.soulmate.api.dialogue.ActionIntent;

import java.util.Optional;

/**
 * Result of parsing a player message through SoulMate's compositional NLU engine.
 */
public record NluParseResult(
		NluIntentFamily family,
		double confidence,
		Optional<ResolvedTarget> target,
		int count,
		boolean russian,
		ActionIntent actionIntent) {

	public static final NluParseResult UNKNOWN = new NluParseResult(
			NluIntentFamily.UNKNOWN, 0.0, Optional.empty(), -1, false, ActionIntent.NONE);

	public NluParseResult {
		family = family != null ? family : NluIntentFamily.UNKNOWN;
		confidence = Double.isFinite(confidence) ? Math.clamp(confidence, 0.0, 1.0) : 0.0;
		target = target != null ? target : Optional.empty();
		actionIntent = actionIntent != null ? actionIntent : ActionIntent.NONE;
	}

	public boolean isRecognized() {
		return family != NluIntentFamily.UNKNOWN && confidence >= 0.5;
	}
}
