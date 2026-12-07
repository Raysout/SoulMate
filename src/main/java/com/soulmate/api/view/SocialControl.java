package com.soulmate.api.view;

import com.soulmate.api.appearance.VoiceEvent;

/**
 * Owner awareness, communication (plain and localized), voice, and protection controls.
 */
public interface SocialControl {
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
