package com.soulmate.ai.mind.home;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.MemoryConsolidationContext;
import com.soulmate.api.mind.MemoryConsolidator;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Brain v3 Home Consolidator: synchronizes {@link HomeAttachmentMemory} with {@link WaypointMemory}
 * and {@code SpatialMemoryView} so confirmed homes and relocations seamlessly update waypoints.
 */
public final class HomeConsolidator implements MemoryConsolidator {
	public static final Identifier ID = SoulMateMod.id("consolidate_home");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int priority() {
		return 45; // Runs right before LandmarkConsolidator (50)
	}

	@Override
	public void consolidate(MemoryConsolidationContext ctx) {
		if (!SoulMateConfig.current().progressionAndCoop().homeDiscoveryEnabled()) {
			return;
		}
		HomeAttachmentMemory homeMem = ctx.memories().get(HomeAttachmentMemory.TYPE);
		Optional<BlockPos3i> active = homeMem.activeHome();
		if (active.isEmpty()) {
			return;
		}
		BlockPos3i homePos = active.get();
		ctx.spatial().rememberAnchor(PointOfInterest.Kind.BED, homePos, ctx.gameTime());
		WaypointMemory waypoints = ctx.memories().get(WaypointMemory.TYPE);
		waypoints.rememberWaypoint("home", homePos, ctx.gameTime());
	}
}
