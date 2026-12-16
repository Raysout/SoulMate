package com.soulmate.api.dialogue;

/**
 * Output of a {@link DialogueProvider} turn: natural-language reply plus an optional structured {@link ActionIntent}.
 */
public record DialogueResponse(
		String replyText,
		ActionIntent intent,
		String providerId) {

	public DialogueResponse {
		replyText = replyText != null ? replyText.trim() : "";
		if (replyText.length() > 600) {
			replyText = replyText.substring(0, 600);
		}
		intent = intent != null ? intent : ActionIntent.NONE;
		providerId = providerId != null ? providerId : "unknown";
	}

	public static DialogueResponse textOnly(String replyText, String providerId) {
		return new DialogueResponse(replyText, ActionIntent.NONE, providerId);
	}
}
