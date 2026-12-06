package com.soulmate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SoulMateSmokeTest {
	@Test
	void modIdIsSoulmate() {
		assertEquals("soulmate", SoulMateMod.MOD_ID);
	}
}
