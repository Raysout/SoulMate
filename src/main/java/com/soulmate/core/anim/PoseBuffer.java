package com.soulmate.core.anim;

import java.util.EnumMap;
import java.util.Map;

/**
 * Per-frame additive pose accumulator across all {@link AnimationBone}s.
 * Keeps animation math decoupled from Minecraft's {@code ModelPart} for fast JUnit testing.
 */
public final class PoseBuffer {
	private final Map<AnimationBone, BoneTransform> transforms = new EnumMap<>(AnimationBone.class);

	public PoseBuffer() {
		reset();
	}

	public void reset() {
		for (AnimationBone bone : AnimationBone.values()) {
			transforms.put(bone, BoneTransform.ZERO);
		}
	}

	public BoneTransform get(AnimationBone bone) {
		return transforms.getOrDefault(bone, BoneTransform.ZERO);
	}

	public void add(AnimationBone bone, BoneTransform delta) {
		if (bone == null || delta == null || delta.isZero()) {
			return;
		}
		transforms.put(bone, get(bone).add(delta));
	}

	public void add(AnimationBone bone, float xRot, float yRot, float zRot) {
		add(bone, BoneTransform.rot(xRot, yRot, zRot));
	}

	public void add(AnimationBone bone, float xRot, float yRot, float zRot, float xOff, float yOff, float zOff) {
		add(bone, new BoneTransform(xRot, yRot, zRot, xOff, yOff, zOff));
	}

	/**
	 * Clamps additive transforms to safe anatomical bounds so armor layers,
	 * {@code BuiltinFemaleChestLayer}, {@code FemaleGenderCompatLayer}, and Look-Before-Act
	 * never clip or detach.
	 */
	public void clampSafeBounds() {
		BoneTransform body = get(AnimationBone.BODY);
		transforms.put(AnimationBone.BODY, new BoneTransform(
				clamp(body.xRot(), -0.45f, 0.55f),
				clamp(body.yRot(), -0.55f, 0.55f),
				clamp(body.zRot(), -0.35f, 0.35f),
				clamp(body.xOff(), -1.5f, 1.5f),
				clamp(body.yOff(), -2.5f, 3.0f),
				clamp(body.zOff(), -1.5f, 1.5f)));

		BoneTransform head = get(AnimationBone.HEAD);
		transforms.put(AnimationBone.HEAD, new BoneTransform(
				clamp(head.xRot(), -0.45f, 0.45f),
				clamp(head.yRot(), -0.50f, 0.50f),
				clamp(head.zRot(), -0.35f, 0.35f),
				clamp(head.xOff(), -1.0f, 1.0f),
				clamp(head.yOff(), -2.5f, 3.0f),
				clamp(head.zOff(), -1.0f, 1.0f)));

		for (AnimationBone limb : new AnimationBone[]{
				AnimationBone.RIGHT_ARM, AnimationBone.LEFT_ARM,
				AnimationBone.RIGHT_LEG, AnimationBone.LEFT_LEG}) {
			BoneTransform t = get(limb);
			transforms.put(limb, new BoneTransform(
					clamp(t.xRot(), -3.1f, 3.1f),
					clamp(t.yRot(), -1.6f, 1.6f),
					clamp(t.zRot(), -1.8f, 1.8f),
					clamp(t.xOff(), -2.0f, 2.0f),
					clamp(t.yOff(), -2.5f, 3.0f),
					clamp(t.zOff(), -2.0f, 2.0f)));
		}
	}

	private static float clamp(float v, float min, float max) {
		if (!Float.isFinite(v)) {
			return 0f;
		}
		return Math.max(min, Math.min(max, v));
	}
}
