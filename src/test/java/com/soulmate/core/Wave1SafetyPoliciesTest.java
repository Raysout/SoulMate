package com.soulmate.core;

import com.soulmate.core.world.LivestockEnclosureDetector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Wave1SafetyPoliciesTest {
	@Test
	void livestockEnclosureDetectorCatchesLarge15x15PenWithoutNearbyFences() {
		// 15x15 pen centered at (0, 64, 0): walls at |x| == 7 or |z| == 7 (> 4 blocks from center!)
		LivestockEnclosureDetector.StandableGrid largePen = (x, y, z) ->
				y == 64 && Math.abs(x) < 7 && Math.abs(z) < 7;
		assertTrue(LivestockEnclosureDetector.isEnclosed(largePen, 0, 64, 0, 12, 220),
				"15x15 enclosed pen must be detected as enclosed livestock");
	}

	@Test
	void livestockEnclosureDetectorAllowsOpenWildField() {
		LivestockEnclosureDetector.StandableGrid openField = (x, y, z) -> y == 64;
		assertFalse(LivestockEnclosureDetector.isEnclosed(openField, 0, 64, 0, 12, 160),
				"Open wild terrain must NOT be classified as enclosed");
	}
}
