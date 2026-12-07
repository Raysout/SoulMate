package com.soulmate.ai.mind;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.ChestCategory;
import com.soulmate.api.mind.ChestRecord;
import com.soulmate.api.mind.DangerZone;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.SpatialMemoryView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Pure-Java dimension-aware spatial memory (Memory v2):
 * partitions base anchors ({@code BED -> WORKSTATION -> CHEST -> CAMPFIRE -> NETHER_PORTAL}),
 * thematic multi-chest inventory records (up to 16/dimension), resource spots (up to 12/kind/dimension),
 * temporary unreachable blacklists, and TTL danger zones (up to 12/dimension) per dimension ID.
 */
public final class SpatialMemory implements SpatialMemoryView {
	private static final PointOfInterest.Kind[] HOME_PRIORITY = {
			PointOfInterest.Kind.BED,
			PointOfInterest.Kind.WORKSTATION,
			PointOfInterest.Kind.CHEST,
			PointOfInterest.Kind.CAMPFIRE,
			PointOfInterest.Kind.NETHER_PORTAL
	};

	public static final int MAX_BLACKLIST_ENTRIES = 64;
	public static final int MAX_RESOURCE_SPOTS_PER_KIND = 12;
	public static final int MAX_CHESTS_PER_DIMENSION = 16;
	public static final int MAX_DANGER_ZONES_PER_DIMENSION = 12;
	private static final double DANGER_MERGE_DIST_SQ = 6.0 * 6.0;

	public record DimensionData(
			Map<PointOfInterest.Kind, BlockPos3i> anchors,
			Map<String, List<BlockPos3i>> resourceSpots,
			List<ChestRecord> chests,
			List<DangerZone> dangerZones) {
		public static final DimensionData EMPTY = new DimensionData(Map.of(), Map.of(), List.of(), List.of());
	}

	private static final class DimensionBucket {
		final EnumMap<PointOfInterest.Kind, BlockPos3i> anchors = new EnumMap<>(PointOfInterest.Kind.class);
		final Map<BlockPos3i, Long> blacklistedPositions = new HashMap<>();
		final Map<String, List<BlockPos3i>> resourceSpots = new HashMap<>();
		final LinkedHashMap<BlockPos3i, ChestRecord> chests = new LinkedHashMap<>();
		final List<DangerZone> dangerZones = new ArrayList<>();

		boolean isEmpty() {
			return anchors.isEmpty() && resourceSpots.isEmpty() && chests.isEmpty() && dangerZones.isEmpty();
		}
	}

	private String activeDimension = DEFAULT_DIMENSION;
	private final Map<String, DimensionBucket> dimensions = new HashMap<>();

	private DimensionBucket activeBucket() {
		return dimensions.computeIfAbsent(activeDimension, k -> new DimensionBucket());
	}

	@Override
	public String activeDimension() {
		return activeDimension;
	}

	@Override
	public void setActiveDimension(String dimensionId) {
		this.activeDimension = (dimensionId == null || dimensionId.isBlank()) ? DEFAULT_DIMENSION : dimensionId;
	}

	@Override
	public void rememberAnchor(PointOfInterest.Kind kind, BlockPos3i pos, long gameTime) {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(pos, "pos");
		if (kind == PointOfInterest.Kind.FLOWER || kind == PointOfInterest.Kind.SHELTER) {
			return;
		}
		DimensionBucket bucket = activeBucket();
		bucket.anchors.put(kind, pos);
		if (kind == PointOfInterest.Kind.CHEST && !bucket.chests.containsKey(pos)) {
			putChestRecord(bucket, new ChestRecord(pos, Set.of(), gameTime));
		}
	}

	@Override
	public Optional<BlockPos3i> homeAnchor() {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null) {
			return Optional.empty();
		}
		for (PointOfInterest.Kind kind : HOME_PRIORITY) {
			BlockPos3i pos = bucket.anchors.get(kind);
			if (pos != null) {
				return Optional.of(pos);
			}
		}
		return Optional.empty();
	}

	@Override
	public Optional<BlockPos3i> anchorOf(PointOfInterest.Kind kind) {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null || kind == null) {
			return Optional.empty();
		}
		return Optional.ofNullable(bucket.anchors.get(kind));
	}

	@Override
	public Map<PointOfInterest.Kind, BlockPos3i> snapshotAnchors() {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null || bucket.anchors.isEmpty()) {
			return Map.of();
		}
		return Collections.unmodifiableMap(new EnumMap<>(bucket.anchors));
	}

	public void loadAnchors(Map<PointOfInterest.Kind, BlockPos3i> saved) {
		DimensionBucket bucket = activeBucket();
		bucket.anchors.clear();
		if (saved != null) {
			bucket.anchors.putAll(saved);
			BlockPos3i chest = saved.get(PointOfInterest.Kind.CHEST);
			if (chest != null && !bucket.chests.containsKey(chest)) {
				putChestRecord(bucket, new ChestRecord(chest, Set.of(), 0L));
			}
		}
	}

	public Map<String, List<BlockPos3i>> snapshotResourceSpots() {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null || bucket.resourceSpots.isEmpty()) {
			return Map.of();
		}
		return copyResourceMap(bucket.resourceSpots);
	}

	public void loadResourceSpots(Map<String, List<BlockPos3i>> saved) {
		loadResourceSpotsInto(activeBucket(), saved);
	}

	@Override
	public void rememberChest(BlockPos3i pos, Set<ChestCategory> categories, long gameTime) {
		if (pos == null) {
			return;
		}
		DimensionBucket bucket = activeBucket();
		bucket.anchors.put(PointOfInterest.Kind.CHEST, pos);
		putChestRecord(bucket, new ChestRecord(pos, categories, gameTime));
	}

	private static void putChestRecord(DimensionBucket bucket, ChestRecord record) {
		bucket.chests.remove(record.pos());
		while (bucket.chests.size() >= MAX_CHESTS_PER_DIMENSION) {
			BlockPos3i oldest = bucket.chests.keySet().iterator().next();
			bucket.chests.remove(oldest);
		}
		bucket.chests.put(record.pos(), record);
	}

	@Override
	public List<ChestRecord> rememberedChests() {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null || bucket.chests.isEmpty()) {
			return List.of();
		}
		return List.copyOf(bucket.chests.values());
	}

	@Override
	public Optional<BlockPos3i> findBestChestForCategory(
			ChestCategory category, BlockPos3i origin, double maxDist, long gameTime) {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null) {
			return Optional.empty();
		}
		double maxDistSq = maxDist * maxDist;
		BlockPos3i bestMatching = null;
		double bestMatchingDistSq = Double.POSITIVE_INFINITY;
		BlockPos3i bestFallback = null;
		double bestFallbackDistSq = Double.POSITIVE_INFINITY;

		for (ChestRecord record : bucket.chests.values()) {
			BlockPos3i pos = record.pos();
			if (isBlacklisted(pos, gameTime)) {
				continue;
			}
			double dSq = distSq(pos, origin);
			if (dSq > maxDistSq) {
				continue;
			}
			if (category != null && category != ChestCategory.MISC && record.hasCategory(category)) {
				if (dSq < bestMatchingDistSq) {
					bestMatchingDistSq = dSq;
					bestMatching = pos;
				}
			} else if (dSq < bestFallbackDistSq) {
				bestFallbackDistSq = dSq;
				bestFallback = pos;
			}
		}
		if (bestMatching != null) {
			return Optional.of(bestMatching);
		}
		if (bestFallback != null) {
			return Optional.of(bestFallback);
		}
		BlockPos3i anchor = bucket.anchors.get(PointOfInterest.Kind.CHEST);
		if (anchor != null && !isBlacklisted(anchor, gameTime) && distSq(anchor, origin) <= maxDistSq) {
			return Optional.of(anchor);
		}
		return Optional.empty();
	}

	@Override
	public List<BlockPos3i> findToolChests(BlockPos3i origin, double maxDist, long gameTime) {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null) {
			return List.of();
		}
		double maxDistSq = maxDist * maxDist;
		List<ChestRecord> candidates = new ArrayList<>();
		for (ChestRecord record : bucket.chests.values()) {
			if (!isBlacklisted(record.pos(), gameTime) && distSq(record.pos(), origin) <= maxDistSq) {
				candidates.add(record);
			}
		}
		candidates.sort(Comparator
				.<ChestRecord>comparingInt(r -> r.hasCategory(ChestCategory.TOOLS) ? 0 : 1)
				.thenComparingDouble(r -> distSq(r.pos(), origin)));
		List<BlockPos3i> result = new ArrayList<>(candidates.size());
		for (int i = 0; i < candidates.size(); i++) {
			result.add(candidates.get(i).pos());
		}
		BlockPos3i anchor = bucket.anchors.get(PointOfInterest.Kind.CHEST);
		if (anchor != null && !result.contains(anchor)
				&& !isBlacklisted(anchor, gameTime) && distSq(anchor, origin) <= maxDistSq) {
			result.add(anchor);
		}
		return result;
	}

	@Override
	public void rememberDangerZone(
			BlockPos3i pos, String reason, float severity, long durationTicks, long gameTime) {
		if (pos == null || durationTicks <= 0L) {
			return;
		}
		DimensionBucket bucket = activeBucket();
		pruneExpiredDangers(bucket, gameTime);
		long expiresAt = gameTime + durationTicks;
		for (int i = 0; i < bucket.dangerZones.size(); i++) {
			DangerZone existing = bucket.dangerZones.get(i);
			if (distSq(existing.pos(), pos) <= DANGER_MERGE_DIST_SQ) {
				float mergedSeverity = Math.max(existing.severity(), severity);
				long mergedExpiry = Math.max(existing.expiresAtTick(), expiresAt);
				bucket.dangerZones.set(i, new DangerZone(pos, reason, mergedSeverity, mergedExpiry));
				return;
			}
		}
		if (bucket.dangerZones.size() >= MAX_DANGER_ZONES_PER_DIMENSION) {
			bucket.dangerZones.remove(0);
		}
		bucket.dangerZones.add(new DangerZone(pos, reason, severity, expiresAt));
	}

	@Override
	public Optional<DangerZone> nearestDangerZone(BlockPos3i origin, double maxDist, long gameTime) {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null || origin == null || bucket.dangerZones.isEmpty()) {
			return Optional.empty();
		}
		pruneExpiredDangers(bucket, gameTime);
		double bestSq = maxDist * maxDist;
		DangerZone best = null;
		for (int i = 0; i < bucket.dangerZones.size(); i++) {
			DangerZone z = bucket.dangerZones.get(i);
			double dSq = distSq(z.pos(), origin);
			if (dSq <= bestSq) {
				bestSq = dSq;
				best = z;
			}
		}
		return Optional.ofNullable(best);
	}

	@Override
	public List<DangerZone> activeDangerZones(long gameTime) {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null || bucket.dangerZones.isEmpty()) {
			return List.of();
		}
		pruneExpiredDangers(bucket, gameTime);
		return List.copyOf(bucket.dangerZones);
	}

	private static void pruneExpiredDangers(DimensionBucket bucket, long gameTime) {
		if (!bucket.dangerZones.isEmpty()) {
			bucket.dangerZones.removeIf(z -> z.isExpired(gameTime));
		}
	}

	@Override
	public void blacklistPos(BlockPos3i pos, long durationTicks, long gameTime) {
		if (pos == null || durationTicks <= 0L) {
			return;
		}
		DimensionBucket bucket = activeBucket();
		if (bucket.blacklistedPositions.size() >= MAX_BLACKLIST_ENTRIES) {
			bucket.blacklistedPositions.entrySet().removeIf(e -> gameTime >= e.getValue());
			if (bucket.blacklistedPositions.size() >= MAX_BLACKLIST_ENTRIES) {
				bucket.blacklistedPositions.clear();
			}
		}
		bucket.blacklistedPositions.put(pos, gameTime + durationTicks);
	}

	@Override
	public boolean isBlacklisted(BlockPos3i pos, long gameTime) {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null || pos == null || bucket.blacklistedPositions.isEmpty()) {
			return false;
		}
		Long expiry = bucket.blacklistedPositions.get(pos);
		if (expiry == null) {
			return false;
		}
		if (gameTime >= expiry) {
			bucket.blacklistedPositions.remove(pos);
			return false;
		}
		return true;
	}

	@Override
	public void rememberResource(String kind, BlockPos3i pos, long gameTime) {
		if (kind == null || kind.isBlank() || pos == null) {
			return;
		}
		DimensionBucket bucket = activeBucket();
		List<BlockPos3i> spots = bucket.resourceSpots.computeIfAbsent(kind, k -> new ArrayList<>());
		if (!spots.contains(pos)) {
			if (spots.size() >= MAX_RESOURCE_SPOTS_PER_KIND) {
				spots.remove(0);
			}
			spots.add(pos);
		}
	}

	@Override
	public Optional<BlockPos3i> nearestResource(String kind, BlockPos3i origin, double maxDist, long gameTime) {
		DimensionBucket bucket = dimensions.get(activeDimension);
		if (bucket == null || kind == null || origin == null) {
			return Optional.empty();
		}
		List<BlockPos3i> spots = bucket.resourceSpots.get(kind);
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
			double dSq = distSq(spot, origin);
			if (dSq <= bestSq) {
				bestSq = dSq;
				best = spot;
			}
		}
		return Optional.ofNullable(best);
	}

	public Map<String, DimensionData> snapshotAllDimensions() {
		if (dimensions.isEmpty()) {
			return Map.of();
		}
		Map<String, DimensionData> out = new HashMap<>();
		for (var entry : dimensions.entrySet()) {
			DimensionBucket bucket = entry.getValue();
			if (bucket.isEmpty()) {
				continue;
			}
			out.put(entry.getKey(), new DimensionData(
					bucket.anchors.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(bucket.anchors)),
					copyResourceMap(bucket.resourceSpots),
					bucket.chests.isEmpty() ? List.of() : List.copyOf(bucket.chests.values()),
					bucket.dangerZones.isEmpty() ? List.of() : List.copyOf(bucket.dangerZones)));
		}
		return Collections.unmodifiableMap(out);
	}

	public void loadAllDimensions(Map<String, DimensionData> saved) {
		dimensions.clear();
		if (saved == null || saved.isEmpty()) {
			return;
		}
		for (var entry : saved.entrySet()) {
			String dim = entry.getKey();
			DimensionData data = entry.getValue();
			if (dim == null || dim.isBlank() || data == null) {
				continue;
			}
			DimensionBucket bucket = new DimensionBucket();
			if (data.anchors() != null) {
				bucket.anchors.putAll(data.anchors());
			}
			loadResourceSpotsInto(bucket, data.resourceSpots());
			if (data.chests() != null) {
				for (ChestRecord c : data.chests()) {
					if (c != null) {
						putChestRecord(bucket, c);
					}
				}
			}
			if (data.dangerZones() != null) {
				for (int i = 0; i < data.dangerZones().size() && bucket.dangerZones.size() < MAX_DANGER_ZONES_PER_DIMENSION; i++) {
					DangerZone z = data.dangerZones().get(i);
					if (z != null) {
						bucket.dangerZones.add(z);
					}
				}
			}
			if (!bucket.isEmpty()) {
				dimensions.put(dim, bucket);
			}
		}
	}

	public void clear() {
		dimensions.clear();
	}

	private static Map<String, List<BlockPos3i>> copyResourceMap(Map<String, List<BlockPos3i>> map) {
		if (map.isEmpty()) {
			return Map.of();
		}
		Map<String, List<BlockPos3i>> copy = new HashMap<>(map.size());
		for (var entry : map.entrySet()) {
			if (!entry.getValue().isEmpty()) {
				copy.put(entry.getKey(), List.copyOf(entry.getValue()));
			}
		}
		return Collections.unmodifiableMap(copy);
	}

	private static void loadResourceSpotsInto(DimensionBucket bucket, Map<String, List<BlockPos3i>> saved) {
		bucket.resourceSpots.clear();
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
				bucket.resourceSpots.put(kind, bounded);
			}
		}
	}

	private static double distSq(BlockPos3i a, BlockPos3i b) {
		if (a == null || b == null) {
			return Double.POSITIVE_INFINITY;
		}
		double dx = a.x() - b.x();
		double dy = a.y() - b.y();
		double dz = a.z() - b.z();
		return dx * dx + dy * dy + dz * dz;
	}
}
