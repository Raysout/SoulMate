package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.pathing.PathStepStatus;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * Reusable active frontier exploration helper for resource-gathering orders ({@code ChopWood}, {@code MineBlocks},
 * {@code FindFood}, and addon tasks).
 * <p>
 * When a task's local scan ({@code 12–16} blocks) finds nothing, instead of failing immediately the companion:
 * <ol>
 *   <li>Checks {@code SpatialMemory.nearestResource} first (visiting previously discovered spots before blind search).</li>
 *   <li>Walks an expanding ring spiral of chunk-safe, hazard-free waypoints up to {@code effectiveExploreRadius()}
 *       ({@code 50–100} blocks, clamped by {@code simulationDistance}) via 3D A* ({@code allowModifyTerrain = false}).</li>
 *   <li>Triggers rolling local rescans every ~10.5 blocks moved and upon reaching each waypoint.</li>
 *   <li>Preserves remaining waypoints across {@link #onPause(BtContext)} interrupts (combat/hunger).</li>
 * </ol>
 */
public final class FrontierExploreHelper {
	public enum StepOutcome {
		EXPLORING,
		READY_TO_RESCAN,
		EXHAUSTED
	}

	private static final int RING_STEP = 26;
	private static final double ROLLING_RESCAN_DIST_SQ = 10.5 * 10.5;
	private static final double WAYPOINT_ARRIVE_DIST_SQ = 3.8 * 3.8;
	private static final long PER_WAYPOINT_TIMEOUT_TICKS = 180L;
	private static final long LOOK_AROUND_TICKS = 8L;

	private static final double[][] RING_ANGLES_DEG = {
			{0.0, 90.0, 180.0, 270.0},
			{45.0, 105.0, 165.0, 225.0, 285.0, 345.0},
			{15.0, 75.0, 135.0, 195.0, 255.0, 315.0}
	};

	private final Deque<BlockPos3i> waypoints = new ArrayDeque<>();
	private String activeResourceKey = "";
	private boolean active = false;
	private boolean exhausted = false;
	private boolean announced = false;
	private int effectiveRadiusUsed = 0;
	private long startedAtGameTime = Long.MIN_VALUE;
	private long maxDurationTicks = 1500L;
	private BlockPos3i currentWaypoint;
	private long waypointStartedAt = Long.MIN_VALUE;
	private long lookAroundUntil = Long.MIN_VALUE;
	private double lastScanX = Double.NaN;
	private double lastScanZ = Double.NaN;

	public boolean isActive() {
		return active;
	}

	public boolean isExhausted() {
		return exhausted;
	}

	public int effectiveRadiusUsed() {
		return effectiveRadiusUsed;
	}

	/**
	 * Attempts to begin active exploration around the companion's current position.
	 *
	 * @return {@code true} if at least one valid exploration waypoint was planned; {@code false} if exploration is
	 * disabled, already exhausted for this order, or no loaded/safe waypoints exist.
	 */
	public boolean tryStart(CompanionView view, long now, String resourceKey, boolean allowUnderground) {
		if (exhausted) {
			return false;
		}
		if (active) {
			return true;
		}
		int maxRadius = view.world().effectiveExploreRadius();
		if (maxRadius < 20) {
			exhausted = true;
			return false;
		}

		BlockPos3i origin = new BlockPos3i(view.body().blockX(), view.body().blockY(), view.body().blockZ());
		boolean preferUnderground = allowUnderground && !view.world().isUnderOpenSky();
		waypoints.clear();

		// Priority #0: check remembered resource spot in SpatialMemory before blind ring search
		if (resourceKey != null && !resourceKey.isBlank()) {
			Optional<BlockPos3i> remembered = view.mind().spatialMemory()
					.nearestResource(resourceKey, origin, maxRadius, now);
			if (remembered.isPresent()) {
				BlockPos3i spot = remembered.get();
				double dSq = spot.distanceSqTo(origin.x() + 0.5, origin.y() + 0.5, origin.z() + 0.5);
				if (dSq >= 100.0) {
					Optional<BlockPos3i> resolved = view.world().resolveExploreWaypoint(
							origin, spot.x() - origin.x(), spot.z() - origin.z(), preferUnderground);
					resolved.ifPresent(waypoints::addLast);
				}
			}
		}

		// Expanding staggered-sector rings out to effectiveRadius
		int ringIdx = 0;
		for (int r = RING_STEP; r <= maxRadius; r += RING_STEP) {
			double[] angles = RING_ANGLES_DEG[Math.min(ringIdx, RING_ANGLES_DEG.length - 1)];
			addRingWaypoints(view, origin, r, angles, preferUnderground);
			ringIdx++;
		}
		if (waypoints.isEmpty()) {
			addRingWaypoints(view, origin, maxRadius, RING_ANGLES_DEG[0], preferUnderground);
		}

		if (waypoints.isEmpty()) {
			exhausted = true;
			return false;
		}

		this.active = true;
		this.activeResourceKey = resourceKey != null ? resourceKey : "";
		this.effectiveRadiusUsed = maxRadius;
		this.startedAtGameTime = now;
		this.maxDurationTicks = Math.max(200L, view.world().maxExploreTicks());
		this.currentWaypoint = null;
		this.waypointStartedAt = Long.MIN_VALUE;
		this.lookAroundUntil = Long.MIN_VALUE;
		this.lastScanX = view.body().x();
		this.lastScanZ = view.body().z();

		if (!announced) {
			announced = true;
			view.social().notifyOwnerLocalized("message.soulmate.exploring_area");
		}
		view.recordTacticalNote("exploring_area");
		return true;
	}

	private void addRingWaypoints(
			CompanionView view, BlockPos3i origin, int radius, double[] anglesDeg, boolean preferUnderground) {
		for (double deg : anglesDeg) {
			double rad = Math.toRadians(deg);
			int ox = (int) Math.round(Math.cos(rad) * radius);
			int oz = (int) Math.round(Math.sin(rad) * radius);
			Optional<BlockPos3i> wp = view.world().resolveExploreWaypoint(origin, ox, oz, preferUnderground);
			if (wp.isPresent() && !waypoints.contains(wp.get())) {
				waypoints.addLast(wp.get());
			}
		}
	}

	/**
	 * Advances exploration by one BT tick.
	 * Callers should run their local target scan whenever {@link StepOutcome#READY_TO_RESCAN} is returned,
	 * and call {@link #onTargetFound(BtContext)} as soon as a valid target is located.
	 */
	public StepOutcome tick(BtContext ctx) {
		if (!active || exhausted) {
			return StepOutcome.EXHAUSTED;
		}
		CompanionView view = ctx.companion();
		var body = view.body();
		var motor = view.motor();
		long now = ctx.gameTime();

		if (now - startedAtGameTime >= maxDurationTicks) {
			finishExhausted(view);
			return StepOutcome.EXHAUSTED;
		}

		// Brief natural glance left/right at an arrived waypoint before moving on
		if (lookAroundUntil != Long.MIN_VALUE) {
			if (now < lookAroundUntil) {
				double side = ((now / 4L) % 2L == 0L) ? 4.0 : -4.0;
				body.lookAt(body.x() + side, body.eyeY(), body.z() + (side > 0 ? 2.0 : -2.0));
				return StepOutcome.EXPLORING;
			}
			lookAroundUntil = Long.MIN_VALUE;
			currentWaypoint = null;
			return StepOutcome.READY_TO_RESCAN;
		}

		// Rolling local rescan every ~10.5 blocks travelled so nearby discoveries abort exploration immediately
		if (!Double.isNaN(lastScanX)) {
			double mdx = body.x() - lastScanX;
			double mdz = body.z() - lastScanZ;
			if (mdx * mdx + mdz * mdz >= ROLLING_RESCAN_DIST_SQ) {
				lastScanX = body.x();
				lastScanZ = body.z();
				return StepOutcome.READY_TO_RESCAN;
			}
		}

		if (currentWaypoint == null) {
			currentWaypoint = waypoints.pollFirst();
			if (currentWaypoint == null) {
				finishExhausted(view);
				return StepOutcome.EXHAUSTED;
			}
			waypointStartedAt = now;
		}

		if (now - waypointStartedAt > PER_WAYPOINT_TIMEOUT_TICKS) {
			motor.stop();
			currentWaypoint = null;
			lastScanX = body.x();
			lastScanZ = body.z();
			return StepOutcome.READY_TO_RESCAN;
		}

		double dx = (currentWaypoint.x() + 0.5) - body.x();
		double dy = (currentWaypoint.y() + 0.5) - body.y();
		double dz = (currentWaypoint.z() + 0.5) - body.z();
		if (dx * dx + dy * dy + dz * dz <= WAYPOINT_ARRIVE_DIST_SQ) {
			motor.stop();
			lastScanX = body.x();
			lastScanZ = body.z();
			lookAroundUntil = now + LOOK_AROUND_TICKS;
			return StepOutcome.READY_TO_RESCAN;
		}

		PathStepStatus step = motor.stepToBlock(
				currentWaypoint.x(), currentWaypoint.y(), currentWaypoint.z(),
				3.2, 1.18, false, false, false);
		if (step == PathStepStatus.ARRIVED) {
			motor.stop();
			lastScanX = body.x();
			lastScanZ = body.z();
			lookAroundUntil = now + LOOK_AROUND_TICKS;
			return StepOutcome.READY_TO_RESCAN;
		}
		if (step == PathStepStatus.UNREACHABLE) {
			motor.stop();
			currentWaypoint = null;
			return StepOutcome.EXPLORING;
		}
		return StepOutcome.EXPLORING;
	}

	/**
	 * Called by the owning task as soon as a valid target is found during or after exploration.
	 */
	public void onTargetFound(BtContext ctx) {
		if (active) {
			ctx.companion().mind().longTermMemory().recordExplorationSuccess(activeResourceKey, ctx.gameTime());
			ctx.companion().mind().driftPersonality(0.01f, 0.0f, 0.0f, 0.0f, 0.0f);
		}
		active = false;
		currentWaypoint = null;
		lookAroundUntil = Long.MIN_VALUE;
		ctx.companion().motor().stop();
	}

	/**
	 * Pauses active movement while preserving remaining waypoints so combat/eating interrupts resume seamlessly.
	 */
	public void onPause(BtContext ctx) {
		ctx.companion().motor().stop();
	}

	/**
	 * Full cleanup when the owning task stops or completes.
	 */
	public void reset(BtContext ctx) {
		waypoints.clear();
		active = false;
		exhausted = false;
		announced = false;
		effectiveRadiusUsed = 0;
		startedAtGameTime = Long.MIN_VALUE;
		currentWaypoint = null;
		waypointStartedAt = Long.MIN_VALUE;
		lookAroundUntil = Long.MIN_VALUE;
		lastScanX = Double.NaN;
		lastScanZ = Double.NaN;
		ctx.companion().motor().stop();
	}

	private void finishExhausted(CompanionView view) {
		active = false;
		exhausted = true;
		currentWaypoint = null;
		waypoints.clear();
		view.motor().stop();
	}
}
