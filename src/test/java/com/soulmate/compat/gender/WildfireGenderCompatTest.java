package com.soulmate.compat.gender;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class WildfireGenderCompatTest {

	@Test
	void usesOfficialMc26ModIdAndFallsBackWhenBridgeInactive() {
		assertEquals("female_gender_mod", WildfireGenderCompat.MOD_ID);
		WildfireGenderCompat.setBridgeActive(false);
		assertFalse(WildfireGenderCompat.isBridgeActive());
		assertFalse(WildfireGenderCompat.overridesBuiltinFemaleLayer());

		WildfireGenderCompat.setBridgeActive(true);
		try {
			assertTrue(WildfireGenderCompat.isBridgeActive());
			assertTrue(WildfireGenderCompat.overridesBuiltinFemaleLayer());
		} finally {
			WildfireGenderCompat.setBridgeActive(false);
		}
	}

	@Test
	void clampsOutOfRangeAndNonFiniteConfigValuesToWildfireBounds() {
		FemaleGenderCompatConfig cfg = new FemaleGenderCompatConfig(
				9.5f,
				-4.0f,
				Float.NaN,
				2.5f,
				-0.5f,
				true,
				false,
				Float.POSITIVE_INFINITY,
				0.01f,
				false);

		assertEquals(FemaleGenderCompatConfig.MAX_BUST_SIZE, cfg.bustSize(), 1e-5f);
		assertEquals(FemaleGenderCompatConfig.MIN_OFFSET_XY, cfg.xOffset(), 1e-5f);
		assertEquals(FemaleGenderCompatConfig.DEFAULT.yOffset(), cfg.yOffset(), 1e-5f);
		assertEquals(FemaleGenderCompatConfig.MAX_OFFSET_Z, cfg.zOffset(), 1e-5f);
		assertEquals(FemaleGenderCompatConfig.MIN_CLEAVAGE, cfg.cleavage(), 1e-5f);
		assertEquals(FemaleGenderCompatConfig.DEFAULT.bounceMultiplier(), cfg.bounceMultiplier(), 1e-5f);
		assertEquals(FemaleGenderCompatConfig.MIN_FLOPPINESS, cfg.floppiness(), 1e-5f);
		assertTrue(cfg.physicsEnabled());
		assertFalse(cfg.uniboob());
		assertFalse(cfg.showInArmor());
	}

	@Test
	void savesAndReloadsJsonConfigAndHandlesCorruptFile(@TempDir Path tempDir) throws Exception {
		Path file = tempDir.resolve("female_gender_compat.json");
		assertEquals(FemaleGenderCompatConfig.DEFAULT, FemaleGenderCompatConfig.load(file));

		FemaleGenderCompatConfig custom = new FemaleGenderCompatConfig(
				0.55f, 0.15f, -0.1f, -0.25f, 0.04f, true, false, 0.28f, 0.65f, false);
		FemaleGenderCompatConfig.save(file, custom);
		assertEquals(custom, FemaleGenderCompatConfig.load(file));

		Files.writeString(file, "{not valid json", StandardCharsets.UTF_8);
		assertEquals(FemaleGenderCompatConfig.DEFAULT, FemaleGenderCompatConfig.load(file));
	}
}
