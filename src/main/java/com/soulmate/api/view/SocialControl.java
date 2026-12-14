package com.soulmate.api.view;

import com.soulmate.api.appearance.VoiceEvent;

/**
 * Owner awareness, communication (plain and localized), voice, and protection controls.
 */
public interface SocialControl {
	SocialControl NOOP = new SocialControl() {
		@Override public boolean isOwnerOnline() { return false; }
		@Override public boolean isOwnerInSameDimension() { return false; }
		@Override public boolean isOwnerInWater() { return false; }
		@Override public double ownerX() { return 0; }
		@Override public double ownerY() { return 0; }
		@Override public double ownerZ() { return 0; }
		@Override public double ownerEyeY() { return 1.62; }
		@Override public double distanceToOwnerSq() { return Double.POSITIVE_INFINITY; }
		@Override public void notifyOwner(String message) {}
		@Override public void playVoice(VoiceEvent event) {}
		@Override public boolean assistOwnerAgainstHostiles(double radius) { return false; }
	};

	boolean isOwnerOnline();

	boolean isOwnerInSameDimension();

	boolean isOwnerInWater();

	double ownerX();

	double ownerY();

	double ownerZ();

	double ownerEyeY();

	double distanceToOwnerSq();

	void notifyOwner(String message);

	/**
	 * Sends a localized message using a Minecraft translation key (e.g. {@code soulmate.msg.order_started}).
	 */
	default void notifyOwnerLocalized(String translationKey, Object... args) {
		notifyOwner(translationKey);
	}

	void playVoice(VoiceEvent event);

	boolean assistOwnerAgainstHostiles(double radius);
}
