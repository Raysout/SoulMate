package com.soulmate.core.anim;

import java.util.Locale;

/**
 * Target skeleton bones for SoulMate's clean-room procedural and keyframe animation engine.
 */
public enum AnimationBone {
	HEAD("head"),
	BODY("body"),
	RIGHT_ARM("right_arm"),
	LEFT_ARM("left_arm"),
	RIGHT_LEG("right_leg"),
	LEFT_LEG("left_leg");

	private final String serializedName;

	AnimationBone(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static AnimationBone fromName(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String norm = raw.trim().toLowerCase(Locale.ROOT);
		for (AnimationBone bone : values()) {
			if (bone.serializedName.equals(norm)) {
				return bone;
			}
		}
		return null;
	}
}
