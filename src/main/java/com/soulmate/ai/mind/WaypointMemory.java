package com.soulmate.ai.mind;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.MemoryFact;
import com.soulmate.api.mind.MemoryFactQuery;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.SpatialMemoryView;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class WaypointMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("waypoints");
	public static final int MAX_WAYPOINTS_PER_DIMENSION = 12;
	public static final int MAX_EDGES_PER_DIMENSION = 32;

	public record Waypoint(String name, BlockPos3i pos, long visitedAtTick) {
		public Waypoint {
			Objects.requireNonNull(name, "name");
			Objects.requireNonNull(pos, "pos");
		}
	}

	public record Edge(String from, String to, double cost, int traversals) {
		public Edge {
			Objects.requireNonNull(from, "from");
			Objects.requireNonNull(to, "to");
			cost = Math.max(1.0, cost);
			traversals = Math.max(1, traversals);
		}
	}

	private record DimensionData(List<Waypoint> waypoints, List<Edge> edges) {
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

	private static final Codec<Edge> EDGE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("a").forGetter(Edge::from),
			Codec.STRING.fieldOf("b").forGetter(Edge::to),
			Codec.DOUBLE.fieldOf("c").forGetter(Edge::cost),
			Codec.INT.optionalFieldOf("n", 1).forGetter(Edge::traversals)
	).apply(instance, Edge::new));

	private static final Codec<DimensionData> DIM_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			WAYPOINT_CODEC.listOf().optionalFieldOf("wps", List.of()).forGetter(DimensionData::waypoints),
			EDGE_CODEC.listOf().optionalFieldOf("edges", List.of()).forGetter(DimensionData::edges)
	).apply(instance, DimensionData::new));

	public static final Codec<WaypointMemory> CODEC = Codec
			.unboundedMap(Codec.STRING, DIM_CODEC)
			.xmap(WaypointMemory::fromEncoded, WaypointMemory::toEncoded);

	public static final MemoryModuleType<WaypointMemory> TYPE = MemoryModuleType
			.of(ID, WaypointMemory::new, CODEC)
			.withSchemaVersion(1, WaypointMemory::migrateFromLegacy);

	private String activeDimension = SpatialMemoryView.DEFAULT_DIMENSION;
	private final Map<String, LinkedHashMap<String, Waypoint>> byDimension = new HashMap<>();
	private final Map<String, LinkedHashMap<String, Edge>> edgesByDimension = new HashMap<>();
	private boolean dirty = true;

	private static JsonElement migrateFromLegacy(int oldVersion, JsonElement raw) {
		if (oldVersion >= 1 || raw == null || !raw.isJsonObject()) {
			return raw;
		}
		JsonObject legacy = raw.getAsJsonObject();
		JsonObject migrated = new JsonObject();
		for (var e : legacy.entrySet()) {
			if (e.getValue().isJsonArray()) {
				JsonObject dimObj = new JsonObject();
				dimObj.add("wps", e.getValue());
				migrated.add(e.getKey(), dimObj);
			} else {
				migrated.add(e.getKey(), e.getValue());
			}
		}
		return migrated;
	}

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
		Waypoint prev = bucket.get(key);
		if (prev != null && prev.pos().equals(pos) && gameTime - prev.visitedAtTick() < 200L) {
			return;
		}
		bucket.remove(key);
		while (bucket.size() >= MAX_WAYPOINTS_PER_DIMENSION) {
			String oldest = bucket.keySet().iterator().next();
			bucket.remove(oldest);
			pruneEdgesFor(activeDimension, oldest);
		}
		bucket.put(key, new Waypoint(key, pos, gameTime));
		dirty = true;
	}

	public boolean removeWaypoint(String rawName) {
		if (rawName == null || rawName.isBlank()) {
			return false;
		}
		String key = rawName.trim().toLowerCase(Locale.ROOT);
		LinkedHashMap<String, Waypoint> bucket = byDimension.get(activeDimension);
		if (bucket == null || bucket.remove(key) == null) {
			return false;
		}
		pruneEdgesFor(activeDimension, key);
		dirty = true;
		return true;
	}

	public void recordEdge(String rawA, String rawB, double cost) {
		if (rawA == null || rawB == null || rawA.isBlank() || rawB.isBlank()) {
			return;
		}
		String a = rawA.trim().toLowerCase(Locale.ROOT);
		String b = rawB.trim().toLowerCase(Locale.ROOT);
		if (a.equals(b)) {
			return;
		}
		LinkedHashMap<String, Waypoint> wps = byDimension.get(activeDimension);
		if (wps == null || !wps.containsKey(a) || !wps.containsKey(b)) {
			return;
		}
		String from = a.compareTo(b) <= 0 ? a : b;
		String to = a.compareTo(b) <= 0 ? b : a;
		String edgeKey = from + "->" + to;
		LinkedHashMap<String, Edge> edges = edgesByDimension.computeIfAbsent(activeDimension, k -> new LinkedHashMap<>());
		Edge existing = edges.get(edgeKey);
		if (existing != null) {
			double blended = existing.cost() * 0.7 + Math.max(1.0, cost) * 0.3;
			edges.put(edgeKey, new Edge(from, to, blended, Math.min(999, existing.traversals() + 1)));
		} else {
			while (edges.size() >= MAX_EDGES_PER_DIMENSION) {
				edges.remove(edges.keySet().iterator().next());
			}
			edges.put(edgeKey, new Edge(from, to, Math.max(1.0, cost), 1));
		}
		dirty = true;
	}

	private void pruneEdgesFor(String dim, String removedNode) {
		LinkedHashMap<String, Edge> edges = edgesByDimension.get(dim);
		if (edges != null) {
			edges.values().removeIf(e -> e.from().equals(removedNode) || e.to().equals(removedNode));
		}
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
			double dSq = distSq(origin, wp.pos());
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

	public List<Edge> edgesInActiveDimension() {
		LinkedHashMap<String, Edge> edges = edgesByDimension.get(activeDimension);
		return edges == null || edges.isEmpty() ? List.of() : List.copyOf(edges.values());
	}

	@Override
	public boolean consumeDirty() {
		boolean was = dirty;
		dirty = false;
		return was;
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
	public List<MemoryFact> exportFacts(MemoryFactQuery query) {
		LinkedHashMap<String, Waypoint> bucket = byDimension.get(activeDimension);
		if (bucket == null || bucket.isEmpty()) {
			return List.of();
		}
		List<MemoryFact> out = new ArrayList<>(bucket.size());
		for (Waypoint wp : bucket.values()) {
			out.add(new MemoryFact(
					ID,
					"waypoint:" + wp.name(),
					wp.name() + " @ " + wp.pos().x() + "," + wp.pos().y() + "," + wp.pos().z(),
					0.68f,
					wp.visitedAtTick()));
		}
		return out;
	}

	@Override
	public String describeForDialogue() {
		LinkedHashMap<String, Waypoint> bucket = byDimension.get(activeDimension);
		if (bucket == null || bucket.isEmpty()) {
			return "";
		}
		return String.join(",", bucket.keySet());
	}

	private static double distSq(BlockPos3i a, BlockPos3i b) {
		double dx = a.x() - b.x();
		double dy = a.y() - b.y();
		double dz = a.z() - b.z();
		return dx * dx + dy * dy + dz * dz;
	}

	private Map<String, DimensionData> toEncoded() {
		if (byDimension.isEmpty()) {
			return Map.of();
		}
		Map<String, DimensionData> out = new HashMap<>();
		for (var e : byDimension.entrySet()) {
			if (!e.getValue().isEmpty()) {
				LinkedHashMap<String, Edge> edges = edgesByDimension.get(e.getKey());
				List<Edge> edgeList = edges == null ? List.of() : List.copyOf(edges.values());
				out.put(e.getKey(), new DimensionData(List.copyOf(e.getValue().values()), edgeList));
			}
		}
		return out;
	}

	private static WaypointMemory fromEncoded(Map<String, DimensionData> saved) {
		WaypointMemory mem = new WaypointMemory();
		if (saved != null) {
			for (var e : saved.entrySet()) {
				if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) {
					continue;
				}
				LinkedHashMap<String, Waypoint> bucket = new LinkedHashMap<>();
				for (Waypoint wp : e.getValue().waypoints()) {
					if (wp != null && bucket.size() < MAX_WAYPOINTS_PER_DIMENSION) {
						bucket.put(wp.name(), wp);
					}
				}
				if (!bucket.isEmpty()) {
					mem.byDimension.put(e.getKey(), bucket);
					LinkedHashMap<String, Edge> edgeMap = new LinkedHashMap<>();
					for (Edge edge : e.getValue().edges()) {
						if (edge != null && bucket.containsKey(edge.from()) && bucket.containsKey(edge.to())
								&& edgeMap.size() < MAX_EDGES_PER_DIMENSION) {
							edgeMap.put(edge.from() + "->" + edge.to(), edge);
						}
					}
					if (!edgeMap.isEmpty()) {
						mem.edgesByDimension.put(e.getKey(), edgeMap);
					}
				}
			}
		}
		mem.dirty = false;
		return mem;
	}
}
