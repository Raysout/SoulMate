package com.soulmate.core.anim;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.Gesture;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side registry for keyframe {@link AnimationClip}s.
 * Supports both code-registered clips (built-ins + client addons) and resource-pack JSON overrides
 * loaded from {@code assets/<namespace>/soulmate/animations/*.json}.
 */
public final class CompanionAnimationClipRegistry {
	private static final Map<Identifier, AnimationClip> STATIC_CLIPS = new ConcurrentHashMap<>();
	private static final Map<Identifier, AnimationClip> RESOURCE_PACK_CLIPS = new ConcurrentHashMap<>();
	private static volatile boolean defaultsRegistered = false;

	private CompanionAnimationClipRegistry() {
	}

	public static synchronized void registerDefaults() {
		if (defaultsRegistered) {
			return;
		}
		defaultsRegistered = true;

		// WAVE: friendly raised right-arm wave + gentle head tilt
		register(new AnimationClip(
				gestureClipId(Gesture.WAVE), 1.2f, true,
				Map.of(
						AnimationBone.RIGHT_ARM, List.of(
								kf(0.00f, -2.35f, 0.0f, 0.15f),
								kf(0.30f, -2.55f, 0.0f, 0.55f),
								kf(0.60f, -2.35f, 0.0f, 0.05f),
								kf(0.90f, -2.55f, 0.0f, 0.55f),
								kf(1.20f, -2.35f, 0.0f, 0.15f)),
						AnimationBone.HEAD, List.of(
								kf(0.00f, 0.0f, 0.0f, 0.08f),
								kf(0.60f, -0.05f, 0.0f, -0.06f),
								kf(1.20f, 0.0f, 0.0f, 0.08f)))));

		// CELEBRATE: both arms raised cheerfully + synchronized upper-body bounce
		register(new AnimationClip(
				gestureClipId(Gesture.CELEBRATE), 1.0f, true,
				Map.of(
						AnimationBone.RIGHT_ARM, List.of(
								kfPos(0.00f, -2.50f, 0.0f, 0.25f, 0f, 0f, 0f),
								kfPos(0.50f, -2.80f, 0.0f, 0.45f, 0f, -0.6f, 0f),
								kfPos(1.00f, -2.50f, 0.0f, 0.25f, 0f, 0f, 0f)),
						AnimationBone.LEFT_ARM, List.of(
								kfPos(0.00f, -2.50f, 0.0f, -0.25f, 0f, 0f, 0f),
								kfPos(0.50f, -2.80f, 0.0f, -0.45f, 0f, -0.6f, 0f),
								kfPos(1.00f, -2.50f, 0.0f, -0.25f, 0f, 0f, 0f)),
						AnimationBone.HEAD, List.of(
								kfPos(0.00f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.50f, -0.04f, 0f, 0f, 0f, -0.6f, 0f),
								kfPos(1.00f, 0f, 0f, 0f, 0f, 0f, 0f)),
						AnimationBone.BODY, List.of(
								kfPos(0.00f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.50f, -0.04f, 0f, 0f, 0f, -0.6f, 0f),
								kfPos(1.00f, 0f, 0f, 0f, 0f, 0f, 0f)))));

		// SHRUG: arms out slightly, subtle head tilt
		register(new AnimationClip(
				gestureClipId(Gesture.SHRUG), 1.1f, false,
				Map.of(
						AnimationBone.RIGHT_ARM, List.of(
								kf(0.00f, 0f, 0f, 0f),
								kf(0.35f, -0.65f, 0.2f, 0.45f),
								kf(0.85f, -0.60f, 0.2f, 0.40f),
								kf(1.10f, 0f, 0f, 0f)),
						AnimationBone.LEFT_ARM, List.of(
								kf(0.00f, 0f, 0f, 0f),
								kf(0.35f, -0.65f, -0.2f, -0.45f),
								kf(0.85f, -0.60f, -0.2f, -0.40f),
								kf(1.10f, 0f, 0f, 0f)),
						AnimationBone.HEAD, List.of(
								kf(0.00f, 0f, 0f, 0f),
								kf(0.40f, 0.05f, 0f, 0.14f),
								kf(1.10f, 0f, 0f, 0f)))));

		// INSPECT: curious lean forward + right hand raised to inspect
		register(new AnimationClip(
				gestureClipId(Gesture.INSPECT), 1.4f, true,
				Map.of(
						AnimationBone.BODY, List.of(
								kf(0.00f, 0.12f, 0f, 0f),
								kf(0.70f, 0.18f, 0.04f, 0f),
								kf(1.40f, 0.12f, 0f, 0f)),
						AnimationBone.RIGHT_ARM, List.of(
								kf(0.00f, -0.75f, -0.15f, 0.05f),
								kf(0.70f, -0.95f, -0.25f, 0.10f),
								kf(1.40f, -0.75f, -0.15f, 0.05f)),
						AnimationBone.HEAD, List.of(
								kf(0.00f, 0.10f, 0f, 0.10f),
								kf(0.70f, 0.15f, 0f, -0.10f),
								kf(1.40f, 0.10f, 0f, 0.10f)))));

		// POKE_AFK: playful gentle tap forward with right arm
		register(new AnimationClip(
				gestureClipId(Gesture.POKE_AFK), 0.9f, true,
				Map.of(
						AnimationBone.RIGHT_ARM, List.of(
								kf(0.00f, -0.6f, 0f, 0f),
								kf(0.35f, -1.45f, -0.1f, 0f),
								kf(0.60f, -0.8f, 0f, 0f),
								kf(0.90f, -0.6f, 0f, 0f)),
						AnimationBone.HEAD, List.of(
								kf(0.00f, 0f, 0f, 0.12f),
								kf(0.45f, -0.05f, 0f, 0.18f),
								kf(0.90f, 0f, 0f, 0.12f)))));

		// DOUBLE_CROUCH: friendly Minecraft peace-crouch dip (all upper-body bones synchronized)
		register(new AnimationClip(
				gestureClipId(Gesture.DOUBLE_CROUCH), 0.8f, true,
				Map.of(
						AnimationBone.BODY, List.of(
								kfPos(0.00f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.20f, 0.22f, 0f, 0f, 0f, 1.1f, 0f),
								kfPos(0.40f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.60f, 0.22f, 0f, 0f, 0f, 1.1f, 0f),
								kfPos(0.80f, 0f, 0f, 0f, 0f, 0f, 0f)),
						AnimationBone.HEAD, List.of(
								kfPos(0.00f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.20f, 0.06f, 0f, 0f, 0f, 1.1f, 0f),
								kfPos(0.40f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.60f, 0.06f, 0f, 0f, 0f, 1.1f, 0f),
								kfPos(0.80f, 0f, 0f, 0f, 0f, 0f, 0f)),
						AnimationBone.RIGHT_ARM, List.of(
								kfPos(0.00f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.20f, 0.10f, 0f, 0f, 0f, 1.1f, 0f),
								kfPos(0.40f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.60f, 0.10f, 0f, 0f, 0f, 1.1f, 0f),
								kfPos(0.80f, 0f, 0f, 0f, 0f, 0f, 0f)),
						AnimationBone.LEFT_ARM, List.of(
								kfPos(0.00f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.20f, 0.10f, 0f, 0f, 0f, 1.1f, 0f),
								kfPos(0.40f, 0f, 0f, 0f, 0f, 0f, 0f),
								kfPos(0.60f, 0.10f, 0f, 0f, 0f, 1.1f, 0f),
								kfPos(0.80f, 0f, 0f, 0f, 0f, 0f, 0f)))));

		// Stage 16: Load all 26 built-in clean-room JSON clips from classpath
		loadBuiltinJsonClipsFromClasspath();
	}

	public static final List<String> BUILTIN_JSON_CLIP_NAMES = List.of(
			"emo_joy_bounce", "emo_sad_sigh", "emo_depressed_slump", "emo_offended_cross_arms",
			"emo_anxious_shiver", "emo_proud_pose",
			"react_shield_eyes", "react_startle_flinch", "react_smell_flower", "react_warm_hands",
			"react_clap_cheer", "react_dance_groove",
			"tactile_pet_head", "tactile_pinch_cheek", "tactile_pat_shoulder", "tactile_ruffle_hair",
			"cutscene_hug", "cutscene_high_five", "cutscene_give_gift", "cutscene_dance_together",
			"cutscene_sit_campfire", "cutscene_share_meal", "cutscene_cheer_up", "cutscene_apologize",
			"gesture_wave", "gesture_celebrate"
	);

	public static void loadBuiltinJsonClipsFromClasspath() {
		ClassLoader cl = CompanionAnimationClipRegistry.class.getClassLoader();
		for (String name : BUILTIN_JSON_CLIP_NAMES) {
			String path = "assets/soulmate/soulmate/animations/" + name + ".json";
			try (InputStream is = cl.getResourceAsStream(path)) {
				if (is == null) {
					continue;
				}
				try (var reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
					JsonElement el = JsonParser.parseReader(reader);
					if (el != null && el.isJsonObject()) {
						register(AnimationClip.fromJson(SoulMateMod.id(name), el.getAsJsonObject()));
					}
				}
			} catch (Exception ignored) {
			}
		}
	}

	public static List<AnimationClip> allOrdered() {
		Map<Identifier, AnimationClip> merged = new LinkedHashMap<>(STATIC_CLIPS);
		merged.putAll(RESOURCE_PACK_CLIPS);
		List<AnimationClip> out = new ArrayList<>(merged.values());
		out.sort(Comparator.comparing(c -> c.id().toString()));
		return List.copyOf(out);
	}

	public static Identifier gestureClipId(Gesture gesture) {
		return SoulMateMod.id("gesture_" + gesture.name().toLowerCase(Locale.ROOT));
	}

	public static void register(AnimationClip clip) {
		Objects.requireNonNull(clip, "clip");
		STATIC_CLIPS.put(clip.id(), clip);
	}

	public static void replaceResourcePackClips(Map<Identifier, AnimationClip> loaded) {
		RESOURCE_PACK_CLIPS.clear();
		if (loaded != null) {
			RESOURCE_PACK_CLIPS.putAll(loaded);
		}
	}

	public static Optional<AnimationClip> get(Identifier id) {
		if (id == null) {
			return Optional.empty();
		}
		AnimationClip override = RESOURCE_PACK_CLIPS.get(id);
		if (override != null) {
			return Optional.of(override);
		}
		return Optional.ofNullable(STATIC_CLIPS.get(id));
	}

	public static int size() {
		return allOrdered().size();
	}

	private static AnimationClip.Keyframe kf(float time, float rx, float ry, float rz) {
		return new AnimationClip.Keyframe(time, BoneTransform.rot(rx, ry, rz), AnimationClip.Easing.EASE_IN_OUT);
	}

	private static AnimationClip.Keyframe kfPos(float time, float rx, float ry, float rz, float px, float py, float pz) {
		return new AnimationClip.Keyframe(time, new BoneTransform(rx, ry, rz, px, py, pz), AnimationClip.Easing.EASE_IN_OUT);
	}
}
