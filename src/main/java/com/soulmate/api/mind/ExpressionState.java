package com.soulmate.api.mind;

import java.util.Objects;

/**
 * 3-channel semantic body expression snapshot (Posture + Gesture + ExpressionMood).
 * Bit-packed into a single synced integer so server Brain v2.1 drives future client 3D animations with 0 custom packets.
 */
public record ExpressionState(Posture posture, Gesture gesture, ExpressionMood mood) {
	public static final ExpressionState DEFAULT = new ExpressionState(
			Posture.NEUTRAL, Gesture.NONE, ExpressionMood.CALM);

	public ExpressionState {
		Objects.requireNonNull(posture, "posture");
		Objects.requireNonNull(gesture, "gesture");
		Objects.requireNonNull(mood, "mood");
	}

	public int pack() {
		return (posture.ordinal() & 0xFF)
				| ((gesture.ordinal() & 0xFF) << 8)
				| ((mood.ordinal() & 0xFF) << 16);
	}

	public static ExpressionState unpack(int packed) {
		Posture[] postures = Posture.values();
		Gesture[] gestures = Gesture.values();
		ExpressionMood[] moods = ExpressionMood.values();
		int p = packed & 0xFF;
		int g = (packed >>> 8) & 0xFF;
		int m = (packed >>> 16) & 0xFF;
		return new ExpressionState(
				p < postures.length ? postures[p] : Posture.NEUTRAL,
				g < gestures.length ? gestures[g] : Gesture.NONE,
				m < moods.length ? moods[m] : ExpressionMood.CALM);
	}
}
