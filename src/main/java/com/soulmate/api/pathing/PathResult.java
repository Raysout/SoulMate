package com.soulmate.api.pathing;

import java.util.List;
import java.util.Objects;

/**
 * Result of a 3D A* pathfinding query with diagnostic metrics for {@code /companion debug}.
 */
public record PathResult(
		Status status,
		List<MoveStep> steps,
		int expandedNodes,
		long elapsedNanos) {

	public enum Status {
		FOUND,
		PARTIAL,
		UNREACHABLE,
		IN_PROGRESS
	}

	public PathResult {
		Objects.requireNonNull(status, "status");
		steps = steps != null ? List.copyOf(steps) : List.of();
	}

	public boolean isFound() {
		return status == Status.FOUND;
	}

	public boolean isPartial() {
		return status == Status.PARTIAL;
	}

	public boolean hasUsablePath() {
		return (status == Status.FOUND || status == Status.PARTIAL) && !steps.isEmpty();
	}

	public double elapsedMillis() {
		return elapsedNanos / 1_000_000.0;
	}
}
