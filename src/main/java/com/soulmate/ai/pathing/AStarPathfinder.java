package com.soulmate.ai.pathing;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.api.pathing.PathCapabilities;
import com.soulmate.api.pathing.PathResult;
import com.soulmate.api.pathing.TerrainView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Clear, pure-Java 3D A* pathfinder supporting both one-shot and budgeted multi-tick execution ({@link BudgetedJob}).
 * Uses {@code long}-packed coordinates and an admissible 3D Octile heuristic {@code f(n) = g(n) + h(n)}.
 */
public final class AStarPathfinder {
	private static final double SQRT2_MINUS_1 = 0.4142135623730951;
	private static final double EYE_HEIGHT = 1.62;

	private AStarPathfinder() {
	}

	/**
	 * Goal definition: stops as soon as the companion can stand at {@code (x, y, z)} within {@code reachRadius}
	 * of the target (measured from eye height when {@code eyeReach == true}), optionally requiring line of sight.
	 */
	public record Goal(
			int targetX,
			int targetY,
			int targetZ,
			double reachRadius,
			boolean eyeReach,
			boolean requireLineOfSight,
			boolean allowThroughLeaves) {

		public static Goal exact(int x, int y, int z) {
			return new Goal(x, y, z, 0.5, false, false, false);
		}

		public static Goal near(int x, int y, int z, double radius) {
			return new Goal(x, y, z, radius, false, false, false);
		}

		public static Goal blockReach(
				int x, int y, int z, double reach, boolean requireLos, boolean allowThroughLeaves) {
			return new Goal(x, y, z, reach, true, requireLos, allowThroughLeaves);
		}

		public boolean isSatisfied(TerrainView terrain, int x, int y, int z) {
			double dx = (targetX + 0.5) - (x + 0.5);
			double dy = (targetY + 0.5) - (eyeReach ? (y + EYE_HEIGHT) : (y + 0.5));
			double dz = (targetZ + 0.5) - (z + 0.5);
			if (dx * dx + dy * dy + dz * dz > reachRadius * reachRadius) {
				return false;
			}
			// For block-reach goals, walk up close horizontally (<= 2.8 blocks) like a real player instead of stopping 4.5 blocks away
			if (eyeReach && reachRadius > 2.8 && (dx * dx + dz * dz) > 2.8 * 2.8) {
				return false;
			}
			return !requireLineOfSight
					|| terrain.hasLineOfSight(x, y, z, targetX, targetY, targetZ, allowThroughLeaves);
		}
	}

	public static PathResult findPath(
			TerrainView terrain,
			BlockPos3i start,
			Goal goal,
			PathCapabilities capabilities) {
		BudgetedJob job = new BudgetedJob(terrain, start, goal, capabilities);
		return job.step(capabilities.maxExpandedNodes());
	}

	/**
	 * Resumable A* search job that expands at most {@code budget} nodes per BT tick so the server never lags.
	 */
	public static final class BudgetedJob {
		private final TerrainView terrain;
		private final Goal goal;
		private final PathCapabilities caps;
		private final PriorityQueue<Node> openSet = new PriorityQueue<>();
		private final Map<Long, Node> allNodes = new HashMap<>(256);
		private final Set<Long> closedSet = new HashSet<>(256);

		private int expandedNodes = 0;
		private long accumulatedNanos = 0L;
		private PathResult finishedResult;

		public BudgetedJob(TerrainView terrain, BlockPos3i start, Goal goal, PathCapabilities caps) {
			this.terrain = terrain;
			this.goal = goal;
			this.caps = caps;

			long startKey = packPos(start.x(), start.y(), start.z());
			double h0 = heuristic(start.x(), start.y(), start.z(), goal);
			Node root = new Node(startKey, start.x(), start.y(), start.z(), null, null, 0.0, h0, 0);
			openSet.add(root);
			allNodes.put(startKey, root);
		}

		public boolean isFinished() {
			return finishedResult != null;
		}

		public PathResult step(int nodeBudget) {
			if (finishedResult != null) {
				return finishedResult;
			}
			long t0 = System.nanoTime();
			int budget = Math.max(1, nodeBudget);
			int expandedThisStep = 0;

			while (!openSet.isEmpty() && expandedThisStep < budget && expandedNodes < caps.maxExpandedNodes()) {
				Node current = openSet.poll();
				if (closedSet.contains(current.key)) {
					continue;
				}
				closedSet.add(current.key);
				expandedNodes++;
				expandedThisStep++;

				if (goal.isSatisfied(terrain, current.x, current.y, current.z)) {
					accumulatedNanos += System.nanoTime() - t0;
					finishedResult = new PathResult(
							PathResult.Status.FOUND,
							reconstructPath(current),
							expandedNodes,
							accumulatedNanos);
					return finishedResult;
				}

				boolean standingOnPlaced = current.incomingStep != null
						&& (current.incomingStep.kind() == MoveStep.Kind.PLACE_BRIDGE
								|| current.incomingStep.kind() == MoveStep.Kind.PILLAR_UP);
				int remainingBlocks = Math.max(0, caps.availablePlaceBlocks() - current.placedBlocks);
				TerrainAnalyzer.forEachNeighbor(
						terrain, caps, current.x, current.y, current.z, goal.targetY(),
						standingOnPlaced, remainingBlocks,
						(step, moveCost) -> relaxNeighbor(current, step, moveCost));
			}

			accumulatedNanos += System.nanoTime() - t0;
			if (openSet.isEmpty() || expandedNodes >= caps.maxExpandedNodes()) {
				finishedResult = new PathResult(
						PathResult.Status.UNREACHABLE, List.of(), expandedNodes, accumulatedNanos);
				return finishedResult;
			}
			return new PathResult(PathResult.Status.IN_PROGRESS, List.of(), expandedNodes, accumulatedNanos);
		}

		private void relaxNeighbor(Node current, MoveStep step, double moveCost) {
			long neighborKey = packPos(step.x(), step.y(), step.z());
			if (closedSet.contains(neighborKey)) {
				return;
			}
			double tentativeG = current.g + moveCost;
			Node existing = allNodes.get(neighborKey);
			if (existing != null && tentativeG >= existing.g) {
				return;
			}
			double f = tentativeG + heuristic(step.x(), step.y(), step.z(), goal);
			int nextPlaced = current.placedBlocks
					+ (step.kind() == MoveStep.Kind.PLACE_BRIDGE || step.kind() == MoveStep.Kind.PILLAR_UP ? 1 : 0);
			Node updated = new Node(neighborKey, step.x(), step.y(), step.z(), current, step, tentativeG, f, nextPlaced);
			allNodes.put(neighborKey, updated);
			openSet.add(updated);
		}

		private static List<MoveStep> reconstructPath(Node goalNode) {
			List<MoveStep> steps = new ArrayList<>();
			Node cursor = goalNode;
			while (cursor != null && cursor.incomingStep != null) {
				steps.add(cursor.incomingStep);
				cursor = cursor.parent;
			}
			Collections.reverse(steps);
			return steps;
		}
	}

	/**
	 * Admissible 3D Octile heuristic (consistent with WALK=1.0, DIAGONAL=1.414, vertical>=1.0).
	 */
	public static double heuristic(int x, int y, int z, Goal goal) {
		double dx = Math.abs(x - goal.targetX());
		double dz = Math.abs(z - goal.targetZ());
		double dy = Math.abs(y - goal.targetY());
		double flatOctile = Math.max(dx, dz) + SQRT2_MINUS_1 * Math.min(dx, dz);
		double raw = flatOctile + dy;
		return Math.max(0.0, raw - goal.reachRadius());
	}

	public static long packPos(int x, int y, int z) {
		return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
	}

	private static final class Node implements Comparable<Node> {
		final long key;
		final int x;
		final int y;
		final int z;
		final Node parent;
		final MoveStep incomingStep;
		final double g;
		final double f;
		final int placedBlocks;

		Node(long key, int x, int y, int z, Node parent, MoveStep incomingStep, double g, double f, int placedBlocks) {
			this.key = key;
			this.x = x;
			this.y = y;
			this.z = z;
			this.parent = parent;
			this.incomingStep = incomingStep;
			this.g = g;
			this.f = f;
			this.placedBlocks = placedBlocks;
		}

		@Override
		public int compareTo(Node other) {
			int cmp = Double.compare(this.f, other.f);
			return cmp != 0 ? cmp : Double.compare(other.g, this.g);
		}
	}
}
