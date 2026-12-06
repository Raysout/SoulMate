package com.soulmate.api.pathing;

/**
 * Runtime status returned by core A* navigation execution on each BT tick.
 */
public enum PathStepStatus {
	PLANNING,
	MOVING,
	ARRIVED,
	UNREACHABLE
}
