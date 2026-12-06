package com.soulmate.api.request;

import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BtNode;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Outcome returned by a {@link CompanionRequestHandler} after evaluating a soft request.
 */
public record RequestResult(
		Outcome outcome,
		String responseMessage,
		VoiceEvent voiceEvent,
		Optional<BtNode> followUpSubtree,
		Optional<Identifier> suggestedTaskId,
		Map<String, String> suggestedTaskParams) {

	public enum Outcome {
		FULFILLED,
		ACCEPTED_ASYNC,
		DECLINED
	}

	public RequestResult {
		Objects.requireNonNull(outcome, "outcome");
		responseMessage = responseMessage != null ? responseMessage : "";
		voiceEvent = voiceEvent != null ? voiceEvent : VoiceEvent.AGREE;
		followUpSubtree = followUpSubtree != null ? followUpSubtree : Optional.empty();
		suggestedTaskId = suggestedTaskId != null ? suggestedTaskId : Optional.empty();
		suggestedTaskParams = suggestedTaskParams != null ? Map.copyOf(suggestedTaskParams) : Map.of();
	}

	public static RequestResult fulfilled(String message, VoiceEvent voice) {
		return new RequestResult(Outcome.FULFILLED, message, voice, Optional.empty(), Optional.empty(), Map.of());
	}

	public static RequestResult declined(String message, VoiceEvent voice) {
		return new RequestResult(Outcome.DECLINED, message, voice, Optional.empty(), Optional.empty(), Map.of());
	}

	public static RequestResult declinedWithSuggestion(
			String message, VoiceEvent voice, Identifier taskId, Map<String, String> taskParams) {
		return new RequestResult(
				Outcome.DECLINED, message, voice, Optional.empty(), Optional.of(taskId), taskParams);
	}

	public static RequestResult asyncSubtree(String message, VoiceEvent voice, BtNode subtree) {
		Objects.requireNonNull(subtree, "subtree");
		return new RequestResult(
				Outcome.ACCEPTED_ASYNC, message, voice, Optional.of(subtree), Optional.empty(), Map.of());
	}
}
