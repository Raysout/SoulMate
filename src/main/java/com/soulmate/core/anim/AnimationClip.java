package com.soulmate.core.anim;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Clean-room keyframe animation clip supporting both code-defined and resource-pack JSON clips.
 */
public final class AnimationClip {
	public enum Layer {
		FULL_BODY("FULL_BODY"),
		UPPER_BODY("UPPER_BODY"),
		HEAD_ONLY("HEAD_ONLY"),
		ADDITIVE_EMOTION("ADDITIVE_EMOTION");

		private final String serializedName;

		Layer(String serializedName) {
			this.serializedName = serializedName;
		}

		public String serializedName() {
			return serializedName;
		}

		public boolean allowsBone(AnimationBone bone) {
			if (bone == null) {
				return false;
			}
			return switch (this) {
				case FULL_BODY, ADDITIVE_EMOTION -> true;
				case UPPER_BODY -> bone == AnimationBone.HEAD || bone == AnimationBone.BODY
						|| bone == AnimationBone.RIGHT_ARM || bone == AnimationBone.LEFT_ARM;
				case HEAD_ONLY -> bone == AnimationBone.HEAD;
			};
		}

		public static Layer fromName(String raw) {
			if (raw == null || raw.isBlank()) {
				return UPPER_BODY;
			}
			return switch (raw.trim().toUpperCase(Locale.ROOT)) {
				case "FULL_BODY" -> FULL_BODY;
				case "HEAD_ONLY" -> HEAD_ONLY;
				case "ADDITIVE_EMOTION" -> ADDITIVE_EMOTION;
				default -> UPPER_BODY;
			};
		}
	}

	public enum Easing {
		LINEAR,
		EASE_IN_OUT,
		EASE_OUT;

		public float apply(float t) {
			float c = Math.max(0f, Math.min(1f, t));
			return switch (this) {
				case LINEAR -> c;
				case EASE_IN_OUT -> c * c * (3f - 2f * c);
				case EASE_OUT -> 1f - (1f - c) * (1f - c);
			};
		}

		public static Easing fromName(String raw) {
			if (raw == null || raw.isBlank()) {
				return EASE_IN_OUT;
			}
			return switch (raw.trim().toLowerCase(Locale.ROOT)) {
				case "linear" -> LINEAR;
				case "ease_out", "easeout" -> EASE_OUT;
				default -> EASE_IN_OUT;
			};
		}
	}

	public record Keyframe(float timeSeconds, BoneTransform transform, Easing easing) {
		public Keyframe {
			timeSeconds = Math.max(0f, timeSeconds);
			transform = transform != null ? transform : BoneTransform.ZERO;
			easing = easing != null ? easing : Easing.EASE_IN_OUT;
		}
	}

	private final Identifier id;
	private final float durationSeconds;
	private final boolean looping;
	private final Layer layer;
	private final float blendInSeconds;
	private final float blendOutSeconds;
	private final Map<AnimationBone, List<Keyframe>> channels;

	public AnimationClip(
			Identifier id,
			float durationSeconds,
			boolean looping,
			Map<AnimationBone, List<Keyframe>> channels) {
		this(id, durationSeconds, looping, Layer.UPPER_BODY, 0.15f, 0.20f, channels);
	}

	public AnimationClip(
			Identifier id,
			float durationSeconds,
			boolean looping,
			Layer layer,
			float blendInSeconds,
			float blendOutSeconds,
			Map<AnimationBone, List<Keyframe>> channels) {
		this.id = Objects.requireNonNull(id, "id");
		this.durationSeconds = Math.max(0.05f, durationSeconds);
		this.looping = looping;
		this.layer = layer != null ? layer : Layer.UPPER_BODY;
		this.blendInSeconds = Float.isFinite(blendInSeconds) ? Math.max(0.0f, Math.min(2.0f, blendInSeconds)) : 0.15f;
		this.blendOutSeconds = Float.isFinite(blendOutSeconds) ? Math.max(0.0f, Math.min(2.0f, blendOutSeconds)) : 0.20f;
		Map<AnimationBone, List<Keyframe>> copy = new EnumMap<>(AnimationBone.class);
		if (channels != null) {
			for (Map.Entry<AnimationBone, List<Keyframe>> entry : channels.entrySet()) {
				if (entry.getKey() != null && entry.getValue() != null && !entry.getValue().isEmpty()) {
					List<Keyframe> sorted = new ArrayList<>(entry.getValue());
					sorted.sort(Comparator.comparingDouble(Keyframe::timeSeconds));
					copy.put(entry.getKey(), List.copyOf(sorted));
				}
			}
		}
		this.channels = Map.copyOf(copy);
	}

	public Identifier id() {
		return id;
	}

	public float durationSeconds() {
		return durationSeconds;
	}

	public boolean looping() {
		return looping;
	}

	public Layer layer() {
		return layer;
	}

	public float blendInSeconds() {
		return blendInSeconds;
	}

	public float blendOutSeconds() {
		return blendOutSeconds;
	}

	public Map<AnimationBone, List<Keyframe>> channels() {
		return channels;
	}

	/**
	 * Samples all bone channels permitted by {@link #layer()} at {@code elapsedSeconds} and blends them additively into {@code out}.
	 */
	public void sample(float elapsedSeconds, float weight, PoseBuffer out) {
		if (weight <= 0.0001f || out == null || channels.isEmpty()) {
			return;
		}
		float t = looping
				? ((elapsedSeconds % durationSeconds) + durationSeconds) % durationSeconds
				: Math.max(0f, Math.min(durationSeconds, elapsedSeconds));

		for (Map.Entry<AnimationBone, List<Keyframe>> entry : channels.entrySet()) {
			if (!layer.allowsBone(entry.getKey())) {
				continue;
			}
			BoneTransform sampled = sampleChannel(entry.getValue(), t);
			if (!sampled.isZero()) {
				out.add(entry.getKey(), sampled.scale(weight));
			}
		}
	}

	private static BoneTransform sampleChannel(List<Keyframe> frames, float t) {
		if (frames.isEmpty()) {
			return BoneTransform.ZERO;
		}
		if (frames.size() == 1 || t <= frames.getFirst().timeSeconds()) {
			return frames.getFirst().transform();
		}
		Keyframe last = frames.getLast();
		if (t >= last.timeSeconds()) {
			return last.transform();
		}
		for (int i = 0; i < frames.size() - 1; i++) {
			Keyframe a = frames.get(i);
			Keyframe b = frames.get(i + 1);
			if (t >= a.timeSeconds() && t <= b.timeSeconds()) {
				float span = b.timeSeconds() - a.timeSeconds();
				if (span <= 0.0001f) {
					return b.transform();
				}
				float localT = (t - a.timeSeconds()) / span;
				float eased = b.easing().apply(localT);
				return BoneTransform.lerp(a.transform(), b.transform(), eased);
			}
		}
		return last.transform();
	}

	/**
	 * Parses a resource-pack JSON clip:
	 * <pre>{@code
	 * {
	 *   "duration": 1.2,
	 *   "looping": false,
	 *   "bones": {
	 *     "right_arm": [
	 *       { "time": 0.0, "rot": [0, 0, 0] },
	 *       { "time": 0.3, "rot": [-2.2, 0, 0.35], "easing": "ease_out" }
	 *     ]
	 *   }
	 * }
	 * }</pre>
	 */
	public static AnimationClip fromJson(Identifier id, JsonObject root) {
		float duration = root.has("duration") ? root.get("duration").getAsFloat() : 1.0f;
		boolean looping = root.has("looping") && root.get("looping").getAsBoolean();
		Layer layer = root.has("layer") ? Layer.fromName(root.get("layer").getAsString()) : Layer.UPPER_BODY;
		float blendIn = root.has("blendIn") ? root.get("blendIn").getAsFloat() : 0.15f;
		float blendOut = root.has("blendOut") ? root.get("blendOut").getAsFloat() : 0.20f;
		Map<AnimationBone, List<Keyframe>> channels = new EnumMap<>(AnimationBone.class);
		if (root.has("bones") && root.get("bones").isJsonObject()) {
			JsonObject bonesObj = root.getAsJsonObject("bones");
			for (Map.Entry<String, JsonElement> entry : bonesObj.entrySet()) {
				AnimationBone bone = AnimationBone.fromName(entry.getKey());
				if (bone == null || !entry.getValue().isJsonArray()) {
					continue;
				}
				List<Keyframe> frames = new ArrayList<>();
				JsonArray arr = entry.getValue().getAsJsonArray();
				for (JsonElement el : arr) {
					if (!el.isJsonObject()) {
						continue;
					}
					JsonObject kf = el.getAsJsonObject();
					float time = kf.has("time") ? kf.get("time").getAsFloat() : 0f;
					float[] rot = readVec3(kf, "rot");
					float[] pos = readVec3(kf, "pos");
					Easing easing = kf.has("easing") ? Easing.fromName(kf.get("easing").getAsString()) : Easing.EASE_IN_OUT;
					frames.add(new Keyframe(time, new BoneTransform(rot[0], rot[1], rot[2], pos[0], pos[1], pos[2]), easing));
				}
				if (!frames.isEmpty()) {
					channels.put(bone, frames);
				}
			}
		}
		return new AnimationClip(id, duration, looping, layer, blendIn, blendOut, channels);
	}

	private static float[] readVec3(JsonObject obj, String key) {
		float[] out = new float[3];
		if (obj.has(key) && obj.get(key).isJsonArray()) {
			JsonArray arr = obj.getAsJsonArray(key);
			for (int i = 0; i < Math.min(3, arr.size()); i++) {
				out[i] = arr.get(i).getAsFloat();
			}
		}
		return out;
	}
}
