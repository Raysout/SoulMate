package com.soulmate.api.dialogue;

import java.util.Objects;

/**
 * Single conversational turn stored in companion dialogue history.
 */
public record DialogueTurn(
		String speaker,
		String text,
		long timestampMs) {

	public static final String SPEAKER_PLAYER = "player";
	public static final String SPEAKER_COMPANION = "companion";

	public DialogueTurn {
		Objects.requireNonNull(speaker, "speaker");
		text = text != null ? text.trim() : "";
		if (text.length() > 512) {
			text = text.substring(0, 512);
		}
	}

	public boolean isPlayer() {
		return SPEAKER_PLAYER.equals(speaker);
	}
}
