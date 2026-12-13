package com.soulmate.core;

import com.soulmate.core.pathing.GlobalPathingBudget;
import com.soulmate.network.PacketRateLimiter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase2SecurityAndBudgetTest {
	@AfterEach
	void tearDown() {
		PacketRateLimiter.clearAll();
		GlobalPathingBudget.reset();
	}

	@Test
	void packetRateLimiterEnforcesPerPlayerWindowAndResetsAfterExpiry() {
		UUID alice = UUID.randomUUID();
		UUID bob = UUID.randomUUID();
		long t0 = 1_000_000_000L;

		assertTrue(PacketRateLimiter.allow(alice, PacketRateLimiter.Category.SKIN_UPLOAD, t0));
		assertTrue(PacketRateLimiter.allow(alice, PacketRateLimiter.Category.SKIN_UPLOAD, t0 + 1_000L));
		assertFalse(PacketRateLimiter.allow(alice, PacketRateLimiter.Category.SKIN_UPLOAD, t0 + 2_000L));
		// Independent player is unaffected
		assertTrue(PacketRateLimiter.allow(bob, PacketRateLimiter.Category.SKIN_UPLOAD, t0 + 2_000L));
		// After 10s window expires, Alice can upload again
		assertTrue(PacketRateLimiter.allow(alice, PacketRateLimiter.Category.SKIN_UPLOAD, t0 + 10_000_000_001L));
	}

	@Test
	void globalPathingBudgetSharesSingleTickPoolAcrossCompanions() {
		GlobalPathingBudget.beginServerTick(2_000_000L);
		assertEquals(1_200_000L, GlobalPathingBudget.allocateForStep(1_200_000L));
		GlobalPathingBudget.recordSpent(1_200_000L);
		assertEquals(800_000L, GlobalPathingBudget.allocateForStep(1_200_000L));
		GlobalPathingBudget.recordSpent(900_000L);
		assertEquals(0L, GlobalPathingBudget.allocateForStep(1_200_000L));

		GlobalPathingBudget.beginServerTick(2_000_000L);
		assertEquals(1_200_000L, GlobalPathingBudget.allocateForStep(1_200_000L));
	}
}
