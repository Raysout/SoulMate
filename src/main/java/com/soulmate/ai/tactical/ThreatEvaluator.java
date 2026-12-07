package com.soulmate.ai.tactical;

import java.util.List;
import java.util.Optional;

/**
 * Pure-Java combat threat prioritization and lateral ranged-strafing calculator.
 * Ranks hostiles by true danger to the owner (active attacker &gt; swelling creeper &gt; creeper &gt; ranged &gt; melee).
 */
public final class ThreatEvaluator {
	private ThreatEvaluator() {
	}

	public record ThreatSnapshot(
			int entityId,
			double distToOwnerSq,
			double distToCompanionSq,
			boolean targetingOwner,
			boolean swellingCreeper,
			boolean isCreeper,
			boolean isRanged) {
	}

	public static double score(ThreatSnapshot t) {
		if (t == null) {
			return Double.NEGATIVE_INFINITY;
		}
		double ownerProximity = 30.0 / (1.0 + Math.sqrt(Math.max(0.0, t.distToOwnerSq())));
		double compProximity = 8.0 / (1.0 + Math.sqrt(Math.max(0.0, t.distToCompanionSq())));
		double bonus = 0.0;
		if (t.targetingOwner()) {
			bonus += 45.0;
		}
		if (t.swellingCreeper()) {
			bonus += 60.0;
		} else if (t.isCreeper()) {
			bonus += 20.0;
		}
		if (t.isRanged()) {
			bonus += 18.0;
		}
		return ownerProximity + compProximity + bonus;
	}

	public static Optional<ThreatSnapshot> selectBest(List<ThreatSnapshot> candidates) {
		if (candidates == null || candidates.isEmpty()) {
			return Optional.empty();
		}
		ThreatSnapshot best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < candidates.size(); i++) {
			ThreatSnapshot c = candidates.get(i);
			double s = score(c);
			if (s > bestScore) {
				bestScore = s;
				best = c;
			}
		}
		return Optional.ofNullable(best);
	}

	/**
	 * Computes an angled weave waypoint toward a ranged attacker (alternating left/right every 24 ticks)
	 * so the companion closes distance without walking straight down an arrow line.
	 */
	public static double[] computeStrafeApproach(
			double compX, double compZ, double threatX, double threatZ, long gameTime) {
		double dx = threatX - compX;
		double dz = threatZ - compZ;
		double dist = Math.hypot(dx, dz);
		if (dist < 1.0) {
			return new double[] {threatX, threatZ};
		}
		double nx = dx / dist;
		double nz = dz / dist;
		double side = ((gameTime / 24L) & 1L) == 0L ? 1.0 : -1.0;
		double perpX = -nz * side;
		double perpZ = nx * side;
		double stepForward = Math.min(2.6, dist * 0.65);
		double weave = Math.min(1.8, dist * 0.35);
		return new double[] {
				compX + nx * stepForward + perpX * weave,
				compZ + nz * stepForward + perpZ * weave
		};
	}
}
