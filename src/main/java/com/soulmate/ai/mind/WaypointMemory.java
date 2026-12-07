package com.soulmate.ai.mind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.SpatialMemoryView;
import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Built-in reference pluggable {@link MemoryModule} (Item #8 of Memory v2):
 * stores named/tagged familiar landmarks per dimension (e.g., {@code home}, {@code mine_entrance}, {@code farm},
 * {@code portal}) using ONLY the public {@link MemoryModuleType} API — zero edits to {@code CompanionEntity} or
 * {@code CompanionRecord} required!
 */
public final class WaypointMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("waypoints");
	public static final int MAX_WAYPOINTS_PER_DIMENSION = 12;

	public record Waypoint(String name, BlockPos3i pos, long visitedAtTick) {
		public Waypoint {
			Objects.requireNonNull(name, "name");
			Objects.requireNonNull(pos, "pos");
		}
	}

	private static final Codec<BlockPos3i> POS_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.fieldOf("x").forGetter(BlockPos3i::x),
			Codec.INT.fieldOf("y").forGetter(BlockPos3i::y),
			Codec.INT.fieldOf("z").forGetter(BlockPos3i::z)
	).apply(instance, BlockPos3i::new));

	private static final Codec<Waypoint> WAYPOINT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("name").forGetter(Waypoint::name),
			POS_CODEC.fieldOf("pos").forGetter(Waypoint::pos),
			Codec.LONG.optionalFieldOf("t", 0L).forGetter(Waypoint::visitedAtTick)
	).apply(instance, Waypoint::new));

	public static final Codec<WaypointMemory> CODEC = Codec
			.unboundedMap(Codec.STRING, WAYPOINT_CODEC.listOf())
			.xmap(WaypointMemory::fromEncoded, WaypointMemory::toEncoded);

	public static final MemoryModuleType<WaypointMemory> TYPE =
			MemoryModuleType.of(ID, WaypointMemory::new, CODEC);

	private String activeDimension = SpatialMemoryView.DEFAULT_DIMENSION;
	private final Map<String, LinkedHashMap<String, Waypoint>> byDimension = new HashMap<>();

	@Override
	public void onDimensionChanged(String dimensionId) {
		this.activeDimension = (dimensionId == null || dimensionId.isBlank())
				? SpatialMemoryView.DEFAULT_DIMENSION
				: dimensionId;
	}

	public void rememberWaypoint(String rawName, BlockPos3i pos, long gameTime) {
		if (rawName == null || rawName.isBlank() || pos == null) {
			return;
		}
		String key = rawName.trim().toLowerCase(Locale.ROOT);
		LinkedHashMap<String, Waypoint> bucket = byDimension.computeIfAbsent(activeDimension, k -> new LinkedHashMap<>());
		bucket.remove(key);
		while (bucket.size() >= MAX_WAYPOINTS_PER_DIMENSION) {
			String oldest = bucket.keySet().iterator().next();
			bucket.remove(oldest);
		}
		bucket.put(key, new Waypoint(key, pos, gameTime));
	}

	public Optional<Waypoint> getWaypoint(String rawName) {
		if (rawName == null || rawName.isBlank()) {
			return Optional.empty();
		}
		LinkedHashMap<String, Waypoint> bucket = byDimension.get(activeDimension);
		return bucket == null ? Optional.empty() : Optional.ofNullable(bucket.get(rawName.trim().toLowerCase(Locale.ROOT)));
	}

	public Optional<Waypoint> nearestWaypoint(BlockPos3i origin, double maxDist) {
		LinkedHashMap<String, Waypoint> bucket = byDimension.get(activeDimension);
		if (bucket == null || origin == null || bucket.isEmpty()) {
			return Optional.empty();
		}
		double bestSq = maxDist * maxDist;
		Waypoint best = null;
		for (Waypoint wp : bucket.values()) {
			double dx = wp.pos().x() - origin.x();
			double dy = wp.pos().y() - origin.y();
			double dz = wp.pos().z() - origin.z();
			double dSq = dx * dx + dy * dy + dz * dz;
			if (dSq <= bestSq) {
				bestSq = dSq;
				best = wp;
			}
		}
		return Optional.ofNullable(best);
	}

	public Map<String, Waypoint> allInActiveDimension() {
		LinkedHashMap<String, Waypoint> bucket = byDimension.get(activeDimension);
		return bucket == null || bucket.isEmpty() ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(bucket));
	}

	@Override
	public boolean isEmpty() {
		for (var bucket : byDimension.values()) {
			if (!bucket.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Override
	public String describeForDialogue() {
		LinkedHashMap<String, Waypoint> bucket = byDimension.get(activeDimension);
		if (bucket == null || bucket.isEmpty()) {
			return "";
		}
		return String.join(",", bucket.keySet());
	}

	private Map<String, java.util.List<Waypoint>> toEncoded() {
		if (byDimension.isEmpty()) {
			return Map.of();
		}
		Map<String, java.util.List<Waypoint>> out = new HashMap<>();
		for (var e : byDimension.entrySet()) {
			if (!e.getValue().isEmpty()) {
				out.put(e.getKey(), java.util.List.copyOf(e.getValue().values()));
			}
		}
		return out;
	}

	private static WaypointMemory fromEncoded(Map<String, java.util.List<Waypoint>> saved) {
		WaypointMemory mem = new WaypointMemory();
		if (saved != null) {
			for (var e : saved.entrySet()) {
				if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) {
					continue;
				}
				LinkedHashMap<String, Waypoint> bucket = new LinkedHashMap<>();
				for (Waypoint wp : e.getValue()) {
					if (wp != null && bucket.size() < MAX_WAYPOINTS_PER_DIMENSION) {
						bucket.put(wp.name(), wp);
					}
				}
				if (!bucket.isEmpty()) {
					mem.byDimension.put(e.getKey(), bucket);
				}
			}
		}
		return mem;
	}
}
