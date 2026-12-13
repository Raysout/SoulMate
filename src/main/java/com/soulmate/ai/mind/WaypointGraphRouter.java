package com.soulmate.ai.mind;

import com.soulmate.api.bt.BlockPos3i;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;

/**
 * Pure-Java micro-Dijkstra router over {@link WaypointMemory} (<= 12 nodes per dimension).
 * Feeds familiar intermediate waypoints to 3D A* on long-range goals (> 32 blocks).
 */
public final class WaypointGraphRouter {
	public static final double MIN_ROUTING_DISTANCE = 32.0;
	private static final double ARRIVAL_RADIUS_SQ = 8.0 * 8.0;
	private static final double IMPLICIT_LINK_MAX_DIST = 64.0;
	private static final double FAMILIAR_DISCOUNT = 0.88;

	private WaypointGraphRouter() {
	}

	public static Optional<BlockPos3i> nextIntermediateWaypoint(
			WaypointMemory memory, BlockPos3i start, BlockPos3i goal) {
		if (memory == null || start == null || goal == null) {
			return Optional.empty();
		}
		double directDist = dist(start, goal);
		if (directDist <= MIN_ROUTING_DISTANCE) {
			return Optional.empty();
		}
		Map<String, WaypointMemory.Waypoint> wps = memory.allInActiveDimension();
		if (wps.isEmpty()) {
			return Optional.empty();
		}

		// Build adjacency over [START, wp_0..wp_k, GOAL]
		String startNode = "__start__";
		String goalNode = "__goal__";
		Map<String, BlockPos3i> coords = new HashMap<>(wps.size() + 2);
		coords.put(startNode, start);
		coords.put(goalNode, goal);
		for (var e : wps.entrySet()) {
			coords.put(e.getKey(), e.getValue().pos());
		}

		Map<String, List<Neighbor>> adj = new HashMap<>();
		adj.put(startNode, new ArrayList<>());
		adj.put(goalNode, new ArrayList<>());
		for (String name : wps.keySet()) {
			adj.put(name, new ArrayList<>());
		}

		// Direct baseline edge (unfamiliar penalty = 1.0)
		adj.get(startNode).add(new Neighbor(goalNode, directDist));

		// Connect start -> waypoints & waypoints -> goal
		for (var e : wps.entrySet()) {
			String name = e.getKey();
			BlockPos3i pos = e.getValue().pos();
			double dStart = dist(start, pos);
			if (dStart * dStart > ARRIVAL_RADIUS_SQ && dStart < directDist) {
				adj.get(startNode).add(new Neighbor(name, dStart));
			}
			double dGoal = dist(pos, goal);
			if (dGoal < directDist) {
				adj.get(name).add(new Neighbor(goalNode, dGoal));
			}
		}

		// Learned familiar edges (slight discount to prefer proven corridors)
		for (WaypointMemory.Edge edge : memory.edgesInActiveDimension()) {
			if (!coords.containsKey(edge.from()) || !coords.containsKey(edge.to())) {
				continue;
			}
			double weighted = edge.cost() * FAMILIAR_DISCOUNT;
			adj.get(edge.from()).add(new Neighbor(edge.to(), weighted));
			adj.get(edge.to()).add(new Neighbor(edge.from(), weighted));
		}

		// Implicit proximity edges between waypoints within 64 blocks
		List<WaypointMemory.Waypoint> wpList = new ArrayList<>(wps.values());
		for (int i = 0; i < wpList.size(); i++) {
			for (int j = i + 1; j < wpList.size(); j++) {
				WaypointMemory.Waypoint a = wpList.get(i);
				WaypointMemory.Waypoint b = wpList.get(j);
				double d = dist(a.pos(), b.pos());
				if (d <= IMPLICIT_LINK_MAX_DIST) {
					double weighted = d * 0.96;
					adj.get(a.name()).add(new Neighbor(b.name(), weighted));
					adj.get(b.name()).add(new Neighbor(a.name(), weighted));
				}
			}
		}

		// Micro-Dijkstra
		Map<String, Double> bestCost = new HashMap<>();
		Map<String, String> parent = new HashMap<>();
		PriorityQueue<QueueEntry> pq = new PriorityQueue<>(Comparator.comparingDouble(QueueEntry::cost));
		bestCost.put(startNode, 0.0);
		pq.add(new QueueEntry(startNode, 0.0));

		while (!pq.isEmpty()) {
			QueueEntry cur = pq.poll();
			if (cur.cost > bestCost.getOrDefault(cur.node, Double.POSITIVE_INFINITY)) {
				continue;
			}
			if (cur.node.equals(goalNode)) {
				break;
			}
			for (Neighbor next : adj.getOrDefault(cur.node, List.of())) {
				double nextCost = cur.cost + next.cost;
				if (nextCost < bestCost.getOrDefault(next.node, Double.POSITIVE_INFINITY)) {
					bestCost.put(next.node, nextCost);
					parent.put(next.node, cur.node);
					pq.add(new QueueEntry(next.node, nextCost));
				}
			}
		}

		// Walk back from goal to find the first hop after start
		String hop = goalNode;
		String prev = parent.get(hop);
		while (prev != null && !prev.equals(startNode)) {
			hop = prev;
			prev = parent.get(hop);
		}
		if (hop.equals(goalNode) || !wps.containsKey(hop)) {
			return Optional.empty();
		}
		return Optional.of(wps.get(hop).pos());
	}

	private record Neighbor(String node, double cost) {
	}

	private record QueueEntry(String node, double cost) {
	}

	private static double dist(BlockPos3i a, BlockPos3i b) {
		double dx = a.x() - b.x();
		double dy = a.y() - b.y();
		double dz = a.z() - b.z();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}
}
