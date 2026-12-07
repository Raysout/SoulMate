package com.soulmate.api.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Dimension-aware spatial memory surface tracking base anchors, thematic chests, resource spots,
 * temporary unreachable blacklists, and danger zones.
 */
public interface SpatialMemoryView {
	String DEFAULT_DIMENSION = "minecraft:overworld";

	void rememberAnchor(PointOfInterest.Kind kind, BlockPos3i pos, long gameTime);

	Optional<BlockPos3i> homeAnchor();

	Optional<BlockPos3i> anchorOf(PointOfInterest.Kind kind);

	Map<PointOfInterest.Kind, BlockPos3i> snapshotAnchors();

	default String activeDimension() {
		return DEFAULT_DIMENSION;
	}

	default void setActiveDimension(String dimensionId) {
	}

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

	default void rememberChest(BlockPos3i pos, Set<ChestCategory> categories, long gameTime) {
		if (pos != null) {
			rememberAnchor(PointOfInterest.Kind.CHEST, pos, gameTime);
		}
	}

	default List<ChestRecord> rememberedChests() {
		return List.of();
	}

	default Optional<BlockPos3i> findBestChestForCategory(
			ChestCategory category, BlockPos3i origin, double maxDist, long gameTime) {
		return anchorOf(PointOfInterest.Kind.CHEST);
	}

	default List<BlockPos3i> findToolChests(BlockPos3i origin, double maxDist, long gameTime) {
		return anchorOf(PointOfInterest.Kind.CHEST).map(List::of).orElse(List.of());
	}

	default void rememberDangerZone(
			BlockPos3i pos, String reason, float severity, long durationTicks, long gameTime) {
	}

	default Optional<DangerZone> nearestDangerZone(BlockPos3i origin, double maxDist, long gameTime) {
		return Optional.empty();
	}

	default List<DangerZone> activeDangerZones(long gameTime) {
		return List.of();
	}
}
