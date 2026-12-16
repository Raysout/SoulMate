package com.soulmate.core.anim;

/**
 * Immutable additive bone transform (rotations in radians, translation offsets in model-space pixels).
 */
public record BoneTransform(
		float xRot,
		float yRot,
		float zRot,
		float xOff,
		float yOff,
		float zOff) {

	public static final BoneTransform ZERO = new BoneTransform(0f, 0f, 0f, 0f, 0f, 0f);

	public BoneTransform add(BoneTransform other) {
		if (other == null || other.isZero()) {
			return this;
		}
		return new BoneTransform(
				xRot + other.xRot,
				yRot + other.yRot,
				zRot + other.zRot,
				xOff + other.xOff,
				yOff + other.yOff,
				zOff + other.zOff);
	}

	public BoneTransform scale(float weight) {
		if (weight == 1.0f) {
			return this;
		}
		if (weight == 0.0f || isZero()) {
			return ZERO;
		}
		return new BoneTransform(
				xRot * weight,
				yRot * weight,
				zRot * weight,
				xOff * weight,
				yOff * weight,
				zOff * weight);
	}

	public boolean isZero() {
		return xRot == 0f && yRot == 0f && zRot == 0f && xOff == 0f && yOff == 0f && zOff == 0f;
	}

	public static BoneTransform lerp(BoneTransform a, BoneTransform b, float t) {
		float c = Math.max(0f, Math.min(1f, t));
		return new BoneTransform(
				a.xRot + (b.xRot - a.xRot) * c,
				a.yRot + (b.yRot - a.yRot) * c,
				a.zRot + (b.zRot - a.zRot) * c,
				a.xOff + (b.xOff - a.xOff) * c,
				a.yOff + (b.yOff - a.yOff) * c,
				a.zOff + (b.zOff - a.zOff) * c);
	}

	public static BoneTransform rot(float xRot, float yRot, float zRot) {
		return new BoneTransform(xRot, yRot, zRot, 0f, 0f, 0f);
	}
}
