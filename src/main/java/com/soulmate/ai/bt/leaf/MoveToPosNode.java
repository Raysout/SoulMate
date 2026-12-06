package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.MemoryKey;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.tactical.TacticalPlan;

import java.util.Optional;

/**
 * Atomic BT leaf powered by SoulMate's core 3D A* navigation engine.
 * Navigates within eye-height {@code reachDistance} of a target {@link BlockPos3i} stored in Blackboard,
 * supporting doors, buttons/levers, fence gates (closing behind), jumping, swimming, bridging, pillaring, and digging.
 */
public final class MoveToPosNode implements BtNode {
	private static final double UNDER_TARGET_HORIZ_SQ = 2.0 * 2.0;
	private static final double MAX_NATURAL_HORIZ_REACH_SQ = 2.8 * 2.8;
	private static final long UNREACHABLE_SETTLE_TICKS = 16L;
	private static final long STUCK_NO_PROGRESS_TICKS = 60L;
	private static final double STUCK_MIN_MOVE_SQ = 0.25 * 0.25;
	private static final double SCAFFOLD_NAV_REACH = 2.6;
	private static final double SCAFFOLD_BREAK_REACH_SQ = 3.2 * 3.2;
	private static final long MAX_SCAFFOLD_TICKS = 180L;
	private static final int MAX_TACTICAL_ATTEMPTS = 1;

	private final MemoryKey<BlockPos3i> targetKey;
	private final double reachDistance;
	private final double reachDistSq;
	private final double speed;
	private final long timeoutTicks;
	private final boolean requireLineOfSight;
	private final boolean allowThroughLeaves;
	private final boolean allowModifyTerrain;

	private long startedAtGameTime = Long.MIN_VALUE;
	private long stalledNearTicks = 0L;
	private long arrivedMismatchTicks = 0L;
	private long noProgressTicks = 0L;
	private double lastPosX = Double.NaN;
	private double lastPosY = Double.NaN;
	private double lastPosZ = Double.NaN;
	private BlockPos3i activeScaffoldPos;
	private BlockPos3i pendingScaffoldDropPos;
	private int scaffoldRemaining = 0;
	private float scaffoldBreakProgress = 0f;
	private long scaffoldElapsedTicks = 0L;
	private int tacticalAttempts = 0;

	public MoveToPosNode(MemoryKey<BlockPos3i> targetKey, double reachDistance, double speed, long timeoutTicks) {
		this(targetKey, reachDistance, speed, timeoutTicks, false, false, true);
	}

	public MoveToPosNode(
			MemoryKey<BlockPos3i> targetKey,
			double reachDistance,
			double speed,
			long timeoutTicks,
			boolean requireLineOfSight,
			boolean allowThroughLeaves) {
		this(targetKey, reachDistance, speed, timeoutTicks, requireLineOfSight, allowThroughLeaves, true);
	}

	public MoveToPosNode(
			MemoryKey<BlockPos3i> targetKey,
			double reachDistance,
			double speed,
			long timeoutTicks,
			boolean requireLineOfSight,
			boolean allowThroughLeaves,
			boolean allowModifyTerrain) {
		this.targetKey = targetKey;
		this.reachDistance = reachDistance;
		this.reachDistSq = reachDistance * reachDistance;
		this.speed = speed;
		this.timeoutTicks = Math.max(20L, timeoutTicks);
		this.requireLineOfSight = requireLineOfSight;
		this.allowThroughLeaves = allowThroughLeaves;
		this.allowModifyTerrain = allowModifyTerrain;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		long now = ctx.gameTime();
		Optional<BlockPos3i> targetOpt = ctx.blackboard().get(targetKey, now);
		if (targetOpt.isEmpty()) {
			return BtStatus.FAILURE;
		}
		BlockPos3i target = targetOpt.get();
		CompanionView view = ctx.companion();

		// Measure reach from eye position (vertical reach up to 4.8) AND walk close horizontally (<= 2.8) like a real player.
		if (isWithinNaturalReach(view, target)
				&& (!requireLineOfSight || view.hasLineOfSightToBlock(target.x(), target.y(), target.z(), allowThroughLeaves))) {
			clearScaffoldState(view);
			view.stopNavigation();
			reset();
			return BtStatus.SUCCESS;
		}

		long dt = Math.max(1L, ctx.deltaTicks());
		if (activeScaffoldPos != null || pendingScaffoldDropPos != null) {
			tickScaffoldGathering(view, dt);
			return BtStatus.RUNNING;
		}

		if (startedAtGameTime == Long.MIN_VALUE) {
			startedAtGameTime = now;
		} else if (now - startedAtGameTime >= timeoutTicks) {
			clearScaffoldState(view);
			view.stopNavigation();
			reset();
			return BtStatus.FAILURE;
		}

		PathStepStatus stepStatus = view.stepAStarToBlock(
				target.x(), target.y(), target.z(),
				reachDistance, speed,
				requireLineOfSight, allowThroughLeaves, allowModifyTerrain);

		if (stepStatus == PathStepStatus.UNREACHABLE) {
			if (allowModifyTerrain && tacticalAttempts < MAX_TACTICAL_ATTEMPTS) {
				Optional<TacticalPlan> planOpt = view.consultTacticalAdvisors(target);
				if (planOpt.isPresent()
						&& planOpt.get().action() == TacticalPlan.Action.GATHER_SCAFFOLD
						&& planOpt.get().focusPos() != null) {
					TacticalPlan plan = planOpt.get();
					tacticalAttempts++;
					activeScaffoldPos = plan.focusPos();
					scaffoldRemaining = Math.max(1, plan.desiredCount());
					scaffoldBreakProgress = 0f;
					scaffoldElapsedTicks = 0L;
					startedAtGameTime = now;
					noProgressTicks = 0L;
					stalledNearTicks = 0L;
					view.stopNavigation();
					return BtStatus.RUNNING;
				}
			}
			view.stopNavigation();
			reset();
			return BtStatus.FAILURE;
		}
		if (stepStatus == PathStepStatus.ARRIVED) {
			if (isWithinNaturalReach(view, target)
					&& (!requireLineOfSight || view.hasLineOfSightToBlock(target.x(), target.y(), target.z(), allowThroughLeaves))) {
				view.stopNavigation();
				reset();
				return BtStatus.SUCCESS;
			}
			// Never deadlock frozen if A* reported ARRIVED while live eye-LOS/reach slightly disagrees
			arrivedMismatchTicks += dt;
			if (arrivedMismatchTicks >= 8L) {
				view.stopNavigation();
				reset();
				return BtStatus.FAILURE;
			}
		} else {
			arrivedMismatchTicks = 0L;
		}
		double dx = (target.x() + 0.5) - view.x();
		double dz = (target.z() + 0.5) - view.z();
		if (dx * dx + dz * dz <= UNDER_TARGET_HORIZ_SQ && !view.isNavigating()) {
			stalledNearTicks += dt;
			if (stalledNearTicks >= UNREACHABLE_SETTLE_TICKS) {
				view.stopNavigation();
				reset();
				return BtStatus.FAILURE;
			}
		} else {
			stalledNearTicks = 0L;
		}

		// Watchdog: abort cleanly if stuck making no physical movement progress (gives extra leeway when breaking/bridging)
		if (Double.isNaN(lastPosX)) {
			lastPosX = view.x();
			lastPosY = view.y();
			lastPosZ = view.z();
			noProgressTicks = 0L;
		} else {
			double mx = view.x() - lastPosX;
			double my = view.y() - lastPosY;
			double mz = view.z() - lastPosZ;
			if (mx * mx + my * my + mz * mz >= STUCK_MIN_MOVE_SQ) {
				lastPosX = view.x();
				lastPosY = view.y();
				lastPosZ = view.z();
				noProgressTicks = 0L;
			} else {
				noProgressTicks += dt;
				if (noProgressTicks >= STUCK_NO_PROGRESS_TICKS) {
					view.stopNavigation();
					reset();
					return BtStatus.FAILURE;
				}
			}
		}

		return BtStatus.RUNNING;
	}

	private void tickScaffoldGathering(CompanionView view, long dt) {
		scaffoldElapsedTicks += dt;
		if (scaffoldElapsedTicks >= MAX_SCAFFOLD_TICKS || (scaffoldRemaining <= 0 && pendingScaffoldDropPos == null)) {
			clearScaffoldState(view);
			view.stopNavigation();
			return;
		}
		if (pendingScaffoldDropPos != null) {
			double dx = (pendingScaffoldDropPos.x() + 0.5) - view.x();
			double dz = (pendingScaffoldDropPos.z() + 0.5) - view.z();
			if (dx * dx + dz * dz <= 1.65 * 1.65) {
				view.pickupNearbyItems(1.75);
				pendingScaffoldDropPos = null;
				advanceScaffoldQueue(view);
				return;
			}
			PathStepStatus walk = view.stepAStarToBlock(
					pendingScaffoldDropPos.x(), pendingScaffoldDropPos.y() + 1, pendingScaffoldDropPos.z(),
					1.35, speed,
					false, true, false);
			if (walk == PathStepStatus.ARRIVED || walk == PathStepStatus.UNREACHABLE) {
				view.pickupNearbyItems(1.75);
				pendingScaffoldDropPos = null;
				advanceScaffoldQueue(view);
			}
			return;
		}
		BlockPos3i pos = activeScaffoldPos;
		if (view.isBlockAirOrReplaceable(pos.x(), pos.y(), pos.z())) {
			pendingScaffoldDropPos = pos;
			activeScaffoldPos = null;
			return;
		}
		if (pos.distanceSqTo(view.x(), view.eyeY(), view.z()) <= SCAFFOLD_BREAK_REACH_SQ) {
			view.stopNavigation();
			view.lookAt(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5);
			view.equipBestToolFor(pos.x(), pos.y(), pos.z());
			float perTick = view.destroyProgressPerTick(pos.x(), pos.y(), pos.z());
			if (perTick <= 0.0f) {
				advanceScaffoldQueue(view);
				return;
			}
			scaffoldBreakProgress += perTick * dt;
			int stage = Math.min(9, (int) (scaffoldBreakProgress * 10.0f));
			view.showBreakStage(pos.x(), pos.y(), pos.z(), stage);
			view.swingHand();
			if (scaffoldBreakProgress >= 1.0f) {
				view.showBreakStage(pos.x(), pos.y(), pos.z(), -1);
				view.breakBlockWithDrops(pos.x(), pos.y(), pos.z());
				pendingScaffoldDropPos = pos;
				activeScaffoldPos = null;
				scaffoldBreakProgress = 0f;
			}
			return;
		}
		PathStepStatus nav = view.stepAStarToBlock(
				pos.x(), pos.y(), pos.z(),
				SCAFFOLD_NAV_REACH, speed,
				false, true, false);
		if (nav == PathStepStatus.UNREACHABLE) {
			clearScaffoldState(view);
			view.stopNavigation();
		}
	}

	private void advanceScaffoldQueue(CompanionView view) {
		if (activeScaffoldPos != null) {
			view.showBreakStage(activeScaffoldPos.x(), activeScaffoldPos.y(), activeScaffoldPos.z(), -1);
		}
		scaffoldBreakProgress = 0f;
		scaffoldRemaining--;
		if (scaffoldRemaining <= 0) {
			activeScaffoldPos = null;
			view.stopNavigation();
			return;
		}
		activeScaffoldPos = view.findSafeScaffoldSourceBlock(6).orElse(null);
		if (activeScaffoldPos == null) {
			view.stopNavigation();
		}
	}

	private void clearScaffoldState(CompanionView view) {
		if (activeScaffoldPos != null) {
			view.showBreakStage(activeScaffoldPos.x(), activeScaffoldPos.y(), activeScaffoldPos.z(), -1);
			activeScaffoldPos = null;
		}
		pendingScaffoldDropPos = null;
		scaffoldRemaining = 0;
		scaffoldBreakProgress = 0f;
		scaffoldElapsedTicks = 0L;
	}

	private boolean isWithinNaturalReach(CompanionView view, BlockPos3i target) {
		if (target.distanceSqTo(view.x(), view.eyeY(), view.z()) > reachDistSq) {
			return false;
		}
		if (reachDistance <= 2.8) {
			return true;
		}
		double hdx = (target.x() + 0.5) - view.x();
		double hdz = (target.z() + 0.5) - view.z();
		return hdx * hdx + hdz * hdz <= MAX_NATURAL_HORIZ_REACH_SQ;
	}

	private void reset() {
		startedAtGameTime = Long.MIN_VALUE;
		stalledNearTicks = 0L;
		arrivedMismatchTicks = 0L;
		noProgressTicks = 0L;
		lastPosX = Double.NaN;
		lastPosY = Double.NaN;
		lastPosZ = Double.NaN;
		activeScaffoldPos = null;
		pendingScaffoldDropPos = null;
		scaffoldRemaining = 0;
		scaffoldBreakProgress = 0f;
		scaffoldElapsedTicks = 0L;
		tacticalAttempts = 0;
	}

	@Override
	public void onStop(BtContext ctx) {
		clearScaffoldState(ctx.companion());
		reset();
		ctx.companion().stopNavigation();
	}
}
