package com.soulmate.api.view;

import com.soulmate.api.mind.CompanionEmote;

/**
 * Physical body, pose, gaze, and animation controls for a companion.
 */
public interface BodyControl {
	double x();

	double y();

	double eyeY();

	double z();

	int blockX();

	int blockY();

	int blockZ();

	float health();

	float maxHealth();

	boolean isInWater();

	void lookAt(double x, double y, double z);

	boolean focusWorldAction(double x, double y, double z);

	void swingHand();

	default void setCrouching(boolean crouching) {
		// Optional body-language hook for social interactions
	}

	default void emitEmote(CompanionEmote emote) {
		// Optional 20 Hz expression hook
	}
}
