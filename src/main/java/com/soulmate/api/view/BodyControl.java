package com.soulmate.api.view;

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
		// Optional body-language hook for future social interactions
	}
}
