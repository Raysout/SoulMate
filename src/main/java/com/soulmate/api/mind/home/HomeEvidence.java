package com.soulmate.api.mind.home;

import com.soulmate.api.bt.BlockPos3i;

/**
 * Evidence breakdown for evaluating whether a location qualifies as the companion's Home (0..100).
 */
public record HomeEvidence(
		BlockPos3i center,
		int roofWallScore,
		int bedScore,
		int nightsStayed,
		int chestScore,
		int workstationScore,
		int cozyScore,
		int totalScore) {

	public static final HomeEvidence EMPTY = new HomeEvidence(
			new BlockPos3i(0, 0, 0), 0, 0, 0, 0, 0, 0, 0);

	public HomeEvidence {
		center = center != null ? center : new BlockPos3i(0, 0, 0);
		roofWallScore = Math.clamp(roofWallScore, 0, 20);
		bedScore = Math.clamp(bedScore, 0, 49);
		nightsStayed = Math.max(0, nightsStayed);
		chestScore = Math.clamp(chestScore, 0, 16);
		workstationScore = Math.clamp(workstationScore, 0, 12);
		cozyScore = Math.clamp(cozyScore, 0, 10);
		totalScore = Math.clamp(totalScore, 0, 100);
	}
}
