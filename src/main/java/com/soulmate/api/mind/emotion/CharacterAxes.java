package com.soulmate.api.mind.emotion;

/**
 * 4 bipolar persistent personality axes in {@code [-1.0f, +1.0f]} that shape emotional sensitivity,
 * dialogue tone, autonomous choices, and order acceptance.
 */
public record CharacterAxes(
		float kindness,
		float courage,
		float sociability,
		float diligence) {

	public static final CharacterAxes BALANCED = new CharacterAxes(0.25f, 0.15f, 0.20f, 0.25f);
	public static final CharacterAxes KIND_CARING = new CharacterAxes(0.80f, 0.10f, 0.50f, 0.45f);
	public static final CharacterAxes FIERCE_BRAVE = new CharacterAxes(-0.45f, 0.85f, 0.15f, 0.55f);
	public static final CharacterAxes SHY_CURIOUS = new CharacterAxes(0.45f, -0.45f, -0.55f, 0.20f);
	public static final CharacterAxes ENERGETIC_HELPER = new CharacterAxes(0.55f, 0.40f, 0.80f, 0.75f);

	public CharacterAxes {
		kindness = clamp(kindness);
		courage = clamp(courage);
		sociability = clamp(sociability);
		diligence = clamp(diligence);
	}

	public DialogueTone resolveTone() {
		if (kindness < -0.15f && courage >= 0.0f) {
			return DialogueTone.FIERCE;
		}
		if (sociability < -0.20f || courage < -0.25f) {
			return DialogueTone.SHY;
		}
		if (sociability >= 0.35f && diligence >= 0.10f) {
			return DialogueTone.ENERGETIC;
		}
		return DialogueTone.GENTLE;
	}

	public CharacterAxes drift(float dKind, float dCourage, float dSocial, float dDiligence) {
		return new CharacterAxes(
				kindness + dKind,
				courage + dCourage,
				sociability + dSocial,
				diligence + dDiligence);
	}

	private static float clamp(float v) {
		if (!Float.isFinite(v)) {
			return 0.0f;
		}
		return Math.max(-1.0f, Math.min(1.0f, v));
	}
}
