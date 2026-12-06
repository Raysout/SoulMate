package com.soulmate.api;

import java.util.UUID;

/**
 * Public, engine-decoupled view and high-level control surface for a SoulMate companion.
 * Exposed to {@code com.soulmate.api.*} so external addons and BT nodes never depend on internal entity classes.
 */
public interface CompanionView {
	UUID companionUuid();

	UUID ownerUuid();

	int generationId();

	double x();

	double y();

	double z();

	boolean isOwnerOnline();

	boolean isOwnerInSameDimension();

	double ownerX();

	double ownerY();

	double ownerZ();

	double ownerEyeY();

	double distanceToOwnerSq();

	void navigateTo(double x, double y, double z, double speedModifier);

	boolean navigateToOwner(double speedModifier);

	void stopNavigation();

	boolean isNavigating();

	void lookAt(double x, double y, double z);

	boolean teleportNearOwner();
}
