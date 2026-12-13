package com.soulmate.ai.mind;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.MemoryConsolidationContext;
import com.soulmate.api.mind.MemoryConsolidator;
import com.soulmate.api.mind.PointOfInterest;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class LandmarkConsolidator implements MemoryConsolidator {
	public static final Identifier ID = SoulMateMod.id("consolidate_landmarks");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int priority() {
		return 50;
	}

	@Override
	public void consolidate(MemoryConsolidationContext ctx) {
		var spatial = ctx.spatial();
		Map<PointOfInterest.Kind, BlockPos3i> anchors = spatial.snapshotAnchors();
		if (anchors.isEmpty() && spatial.homeAnchor().isEmpty()) {
			return;
		}
		WaypointMemory waypoints = ctx.memories().get(WaypointMemory.TYPE);
		long now = ctx.gameTime();
		spatial.homeAnchor().ifPresent(pos -> waypoints.rememberWaypoint("home", pos, now));
		for (var entry : anchors.entrySet()) {
			String name = switch (entry.getKey()) {
				case BED -> "bed";
				case NETHER_PORTAL -> "portal";
				case WORKSTATION -> "base_workbench";
				case CHEST -> "base_chest";
				default -> null;
			};
			if (name != null) {
				waypoints.rememberWaypoint(name, entry.getValue(), now);
			}
		}
		List<WaypointMemory.Waypoint> all = new ArrayList<>(waypoints.allInActiveDimension().values());
		for (int i = 0; i < all.size(); i++) {
			for (int j = i + 1; j < all.size(); j++) {
				WaypointMemory.Waypoint a = all.get(i);
				WaypointMemory.Waypoint b = all.get(j);
				double dx = a.pos().x() - b.pos().x();
				double dy = a.pos().y() - b.pos().y();
				double dz = a.pos().z() - b.pos().z();
				double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (dist >= 6.0 && dist <= 64.0) {
					waypoints.recordEdge(a.name(), b.name(), dist);
				}
			}
		}
	}
}
