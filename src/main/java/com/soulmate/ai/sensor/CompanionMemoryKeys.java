package com.soulmate.ai.sensor;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.MemoryKey;

public final class CompanionMemoryKeys {
	public static final MemoryKey<Boolean> OWNER_PRESENT =
			MemoryKey.of(SoulMateMod.id("owner_present"), Boolean.class);
	public static final MemoryKey<Double> OWNER_DISTANCE_SQ =
			MemoryKey.of(SoulMateMod.id("owner_distance_sq"), Double.class);
	public static final MemoryKey<String> OWNER_POS_SUMMARY =
			MemoryKey.of(SoulMateMod.id("owner_pos"), String.class);
	public static final MemoryKey<String> COMPANION_POS_SUMMARY =
			MemoryKey.of(SoulMateMod.id("companion_pos"), String.class);

	private CompanionMemoryKeys() {
	}
}
