package com.soulmate.api.mind.emotion;

/**
 * Reason why a companion emotionally declined a non-emergency order or request.
 */
public enum OrderRefusalReason {
	NONE,
	OFFENDED,
	ANGRY,
	BURNOUT_DEPRESSION;

	public boolean isRefused() {
		return this != NONE;
	}

	public String translationKey() {
		return "refusal.soulmate." + name().toLowerCase(java.util.Locale.ROOT);
	}
}
