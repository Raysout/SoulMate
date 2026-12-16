package com.soulmate.api.mind.emotion;

import java.util.Locale;

/**
 * 4 expressive speech tones derived from {@link CharacterAxes}.
 */
public enum DialogueTone {
	GENTLE,
	FIERCE,
	SHY,
	ENERGETIC;

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String translationKey() {
		return "tone.soulmate." + key();
	}
}
