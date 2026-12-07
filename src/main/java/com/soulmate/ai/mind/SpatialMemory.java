package com.soulmate.ai.mind;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.SpatialMemoryView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure-Java spatial memory of the owner's base/home anchors (bed, workstation, chest, campfire).
 * Prioritizes {@code BED -> WORKSTATION -> CHEST -> CAMPFIRE} when resolving the primary home anchor.
 */
public final class SpatialMemory implements SpatialMemoryView {
	private static final PointOfInterest.Kind[] HOME_PRIORITY = {
			PointOfInterest.Kind.BED,
			PointOfInterest.Kind.WORKSTATION,
			PointOfInterest.Kind.CHEST,
			PointOfInterest.Kind.CAMPFIRE
	};

	private static final int MAX_BLACKLIST_ENTRIES = 64;
	private static final int MAX_RESOURCE_SPOTS_PER_KIND = 12;

	private final EnumMap<PointOfInterest.Kind, BlockPos3i> anchors = new EnumMap<>(PointOfInterest.Kind.class);
	private final Map<BlockPos3i, Long> blacklistedPositions = new HashMap<>();
	private final Map<String, List<BlockPos3i>> resourceSpots = new HashMap<>();

	@Override
	public void rememberAnchor(PointOfInterest.Kind kind, BlockPos3i pos, long gameTime) {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(pos, "pos");
		if (kind == PointOfInterest.Kind.FLOWER || kind == PointOfInterest.Kind.SHELTER) {
			return;
		}
		anchors.put(kind, pos);
	}

	@Override
	public Optional<BlockPos3i> homeAnchor() {
		for (PointOfInterest.Kind kind : HOME_PRIORITY) {
			BlockPos3i pos = anchors.get(kind);
			if (pos != null) {
				return Optional.of(pos);
			}
		}
		return Optional.empty();
	}

	@Override
	public Optional<BlockPos3i> anchorOf(PointOfInterest.Kind kind) {
		return Optional.ofNullable(anchors.get(kind));
	}

	@Override
	public Map<PointOfInterest.Kind, BlockPos3i> snapshotAnchors() {
		return Collections.unmodifiableMap(new EnumMap<>(anchors));
	}

	public void loadAnchors(Map<PointOfInterest.Kind, BlockPos3i> saved) {
		anchors.clear();
		if (saved != null) {
			anchors.putAll(saved);
		}
	}

	public Map<String, List<BlockPos3i>> snapshotResourceSpots() {
		if (resourceSpots.isEmpty()) {
			return Map.of();
		}
		Map<String, List<BlockPos3i>> copy = new HashMap<>(resourceSpots.size());
		for (var entry : resourceSpots.entrySet()) {
			copy.put(entry.getKey(), List.copyOf(entry.getValue()));
		}
		return Collections.unmodifiableMap(copy);
	}

	public void loadResourceSpots(Map<String, List<BlockPos3i>> saved) {
		resourceSpots.clear();
		if (saved == null) {
			return;
		}
		for (var entry : saved.entrySet()) {
			String kind = entry.getKey();
			List<BlockPos3i> list = entry.getValue();
			if (kind == null || kind.isBlank() || list == null || list.isEmpty()) {
				continue;
			}
			List<BlockPos3i> bounded = new ArrayList<>(Math.min(list.size(), MAX_RESOURCE_SPOTS_PER_KIND));
			for (int i = 0; i < list.size() && bounded.size() < MAX_RESOURCE_SPOTS_PER_KIND; i++) {
				BlockPos3i pos = list.get(i);
				if (pos != null && !bounded.contains(pos)) {
					bounded.add(pos);
				}
			}
			if (!bounded.isEmpty()) {
				resourceSpots.put(kind, bounded);
			}
		}
	}

	@Override
	public void blacklistPos(BlockPos3i pos, long durationTicks, long gameTime) {
		if (pos == null || durationTicks <= 0L) {
			return;
		}
		if (blacklistedPositions.size() >= MAX_BLACKLIST_ENTRIES) {
			blacklistedPositions.entrySet().removeIf(e -> gameTime >= e.getValue());
			if (blacklistedPositions.size() >= MAX_BLACKLIST_ENTRIES) {
				blacklistedPositions.clear();
			}
		}
		blacklistedPositions.put(pos, gameTime + durationTicks);
	}

	@Override
	public boolean isBlacklisted(BlockPos3i pos, long gameTime) {
		if (pos == null || blacklistedPositions.isEmpty()) {
			return false;
		}
		Long expiry = blacklistedPositions.get(pos);
		if (expiry == null) {
			return false;
		}
		if (gameTime >= expiry) {
			blacklistedPositions.remove(pos);
			return false;
		}
		return true;
	}

	@Override
	public void rememberResource(String kind, BlockPos3i pos, long gameTime) {
		if (kind == null || kind.isBlank() || pos == null) {
			return;
		}
		List<BlockPos3i> spots = resourceSpots.computeIfAbsent(kind, k -> new ArrayList<>());
		if (!spots.contains(pos)) {
			if (spots.size() >= MAX_RESOURCE_SPOTS_PER_KIND) {
				spots.remove(0);
			}
			spots.add(pos);
		}
	}

	@Override
	public Optional<BlockPos3i> nearestResource(String kind, BlockPos3i origin, double maxDist, long gameTime) {
		if (kind == null || origin == null) {
			return Optional.empty();
		}
		List<BlockPos3i> spots = resourceSpots.get(kind);
		if (spots == null || spots.isEmpty()) {
			return Optional.empty();
		}
		double bestSq = maxDist * maxDist;
		BlockPos3i best = null;
		for (int i = 0; i < spots.size(); i++) {
			BlockPos3i spot = spots.get(i);
			if (isBlacklisted(spot, gameTime)) {
				continue;
			}
			double dx = spot.x() - origin.x();
			double dy = spot.y() - origin.y();
			double dz = spot.z() - origin.z();
			double dSq = dx * dx + dy * dy + dz * dz;
			if (dSq <= bestSq) {
				bestSq = dSq;
				best = spot;
			}
		}
		return Optional.ofNullable(best);
	}

	public void clear() {
		anchors.clear();
		blacklistedPositions.clear();
		resourceSpots.clear();
	}
}
