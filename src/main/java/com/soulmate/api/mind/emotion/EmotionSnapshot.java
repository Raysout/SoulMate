package com.soulmate.api.mind.emotion;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of a companion's emotional state and personality axes.
 */
public record EmotionSnapshot(
		Map<EmotionType, Float> levels,
		EmotionType dominant,
		CharacterAxes axes,
		DialogueTone tone,
		float burnout,
		OrderRefusalReason refusalReason,
		List<String> recentTriggers) {

	public EmotionSnapshot {
		EnumMap<EmotionType, Float> copy = new EnumMap<>(EmotionType.class);
		for (EmotionType t : EmotionType.values()) {
			float v = levels != null ? levels.getOrDefault(t, 0.0f) : 0.0f;
			copy.put(t, Math.max(0.0f, Math.min(1.0f, Float.isFinite(v) ? v : 0.0f)));
		}
		levels = Map.copyOf(copy);
		dominant = dominant != null ? dominant : EmotionType.JOY;
		axes = axes != null ? axes : CharacterAxes.BALANCED;
		tone = tone != null ? tone : axes.resolveTone();
		burnout = Math.max(0.0f, Math.min(1.0f, Float.isFinite(burnout) ? burnout : 0.0f));
		refusalReason = refusalReason != null ? refusalReason : OrderRefusalReason.NONE;
		recentTriggers = recentTriggers != null ? List.copyOf(recentTriggers) : List.of();
	}

	public float levelOf(EmotionType type) {
		return levels.getOrDefault(type, 0.0f);
	}
}
