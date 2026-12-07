package com.soulmate.api.view;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.Posture;

import java.util.Optional;

/**
 * Physical body, pose, semantic expression channels, gaze, and animation controls for a companion.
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

	default void setPosture(Posture posture) {
		// Semantic posture channel for future 3D animations
	}

	default void playGesture(Gesture gesture, int durationTicks) {
		// Semantic upper-body gesture channel
	}

	default void setExpressionMood(ExpressionMood mood) {
		// Semantic mood/facial tone channel
	}

	default ExpressionState expressionState() {
		return ExpressionState.DEFAULT;
	}

	default CompanionVitals vitals() {
		return CompanionVitals.DEFAULT;
	}

	default void addExhaustion(float amount) {
		// Optional hunger/stamina exhaustion hook
	}

	default void restoreFood(int nutrition, float saturation) {
		// Optional food restoration hook
	}

	default void heal(float amount) {
		// Optional healing hook
	}

	default double horizontalSpeed() {
		return 0.0;
	}

	default boolean isSleeping() {
		return false;
	}

	default boolean startSleepingAt(int bedX, int bedY, int bedZ) {
		return false;
	}

	default void stopSleeping() {
	}

	default boolean isRidingVehicle() {
		return false;
	}

	default boolean isOwnerRidingVehicle() {
		return false;
	}

	default Optional<BlockPos3i> findCoopVehiclePos() {
		return Optional.empty();
	}

	default boolean mountCoopVehicle() {
		return false;
	}

	default void dismountVehicle() {
	}
}
