package com.soulmate.api.mind.emotion;

import java.util.Locale;

/**
 * 12 continuous emotional channels driving companion behavior, dialogue tone, refusals, and animations (Chapter 2).
 */
public enum EmotionType {
	JOY(0xFFF5C84C, false),
	SADNESS(0xFF5B8FD9, true),
	DEPRESSION(0xFF475569, true),
	ANGER(0xFFE05252, true),
	OFFENDED(0xFFD97757, true),
	AFFECTION(0xFFF472B6, false),
	CURIOSITY(0xFF38BDF8, false),
	ANXIETY(0xFFA78BFA, true),
	PRIDE(0xFFFBBF24, false),
	GRATITUDE(0xFF4ADE80, false),
	PLAYFULNESS(0xFF2DD4BF, false),
	LONELINESS(0xFF94A3B8, true);

	private final int accentRgb;
	private final boolean negative;

	EmotionType(int accentRgb, boolean negative) {
		this.accentRgb = accentRgb;
		this.negative = negative;
	}

	public int accentRgb() {
		return accentRgb;
	}

	public boolean isNegative() {
		return negative;
	}

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String translationKey() {
		return "emotion.soulmate." + key();
	}

	public String hintKey() {
		return "emotion.soulmate." + key() + ".hint";
	}

	public static EmotionType fromKey(String raw) {
		if (raw == null || raw.isBlank()) {
			return JOY;
		}
		String norm = raw.trim().toUpperCase(Locale.ROOT);
		for (EmotionType type : values()) {
			if (type.name().equals(norm)) {
				return type;
			}
		}
		return JOY;
	}
}
