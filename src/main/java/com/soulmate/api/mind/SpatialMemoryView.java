package com.soulmate.api.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Map;
import java.util.Optional;

/**
 * Spatial home/base memory surface tracking discovered player home anchors (bed, workstation, chest, campfire).
 */
public interface SpatialMemoryView {
	void rememberAnchor(PointOfInterest.Kind kind, BlockPos3i pos, long gameTime);

	Optional<BlockPos3i> homeAnchor();

	Optional<BlockPos3i> anchorOf(PointOfInterest.Kind kind);

	Map<PointOfInterest.Kind, BlockPos3i> snapshotAnchors();

	default void blacklistPos(BlockPos3i pos, long durationTicks, long gameTime) {
	}

	default boolean isBlacklisted(BlockPos3i pos, long gameTime) {
		return false;
	}

	default void rememberResource(String kind, BlockPos3i pos, long gameTime) {
	}

	default Optional<BlockPos3i> nearestResource(String kind, BlockPos3i origin, double maxDist, long gameTime) {
		return Optional.empty();
	}
}
