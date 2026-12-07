package com.soulmate.api.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Objects;

/**
 * Remembered hazardous or high-damage location (death site, heavy ambush, lava pocket) with TTL decay.
 */
public record DangerZone(
		BlockPos3i pos,
		String reason,
		float severity,
		long expiresAtTick) {

	public DangerZone {
		Objects.requireNonNull(pos, "pos");
		reason = reason == null ? "" : reason;
		severity = Math.max(0.1f, Math.min(3.0f, Float.isFinite(severity) ? severity : 1.0f));
	}

	public boolean isExpired(long gameTime) {
		return expiresAtTick > 0L && gameTime >= expiresAtTick;
	}
}
