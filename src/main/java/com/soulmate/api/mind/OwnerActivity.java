package com.soulmate.api.mind;

/**
 * High-level observed activity of the companion's owner.
 * Produced by sensors and consumed by utility impulses, future reactions, and dialogue builders.
 */
public enum OwnerActivity {
	UNKNOWN,
	IDLE,
	MOVING,
	CROUCHING,
	SLEEPING,
	IN_WATER,
	LOW_HEALTH
}
