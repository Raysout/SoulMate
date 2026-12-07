package com.soulmate.ai.sensor;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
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
	public static final MemoryKey<BlockPos3i> TASK_TARGET_POS =
			MemoryKey.of(SoulMateMod.id("task_target_pos"), BlockPos3i.class);
	public static final MemoryKey<BlockPos3i> TASK_CHEST_POS =
			MemoryKey.of(SoulMateMod.id("task_chest_pos"), BlockPos3i.class);
	public static final MemoryKey<Integer> TASK_PROGRESS_COUNT =
			MemoryKey.of(SoulMateMod.id("task_progress_count"), Integer.class);

	private CompanionMemoryKeys() {
	}
}
