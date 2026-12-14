package com.soulmate.ai.tactical;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.pathing.PathStepStatus;

/**
 * Self-contained tactical BT action that walks to 1-4 safe natural earth blocks, mines them with
 * honest break stages, and physically steps over to collect the dropped dirt for scaffolding.
 */
public final class GatherScaffoldActionNode implements BtNode {
	private static final double NAV_REACH = 2.6;
	private static final double BREAK_REACH_SQ = 3.2 * 3.2;
	private static final long MAX_TICKS = 180L;

	private final double speed;
	private BlockPos3i activeScaffoldPos;
	private BlockPos3i pendingDropPos;
	private int remaining;
	private float breakProgress = 0.0f;
	private long elapsedTicks = 0L;

	public GatherScaffoldActionNode(BlockPos3i initialBlockPos, int count, double speed) {
		this.activeScaffoldPos = initialBlockPos;
		this.remaining = Math.max(1, count);
		this.speed = speed;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		long dt = Math.max(1L, ctx.deltaTicks());
		elapsedTicks += dt;
		if (elapsedTicks >= MAX_TICKS || (remaining <= 0 && pendingDropPos == null)) {
			clearState(view);
			view.motor().stop();
			return BtStatus.SUCCESS;
		}

		if (pendingDropPos != null) {
			double dx = (pendingDropPos.x() + 0.5) - view.x();
			double dz = (pendingDropPos.z() + 0.5) - view.z();
			if (dx * dx + dz * dz <= 1.65 * 1.65) {
				view.pickupNearbyItems(1.75);
				pendingDropPos = null;
				advanceQueue(view);
				return (activeScaffoldPos == null && pendingDropPos == null) ? BtStatus.SUCCESS : BtStatus.RUNNING;
			}
			PathStepStatus walk = view.motor().stepToBlock(
					pendingDropPos.x(), pendingDropPos.y() + 1, pendingDropPos.z(),
					1.35, speed, false, true, false);
			if (walk == PathStepStatus.ARRIVED || walk == PathStepStatus.UNREACHABLE) {
				view.pickupNearbyItems(1.75);
				pendingDropPos = null;
				advanceQueue(view);
			}
			return (activeScaffoldPos == null && pendingDropPos == null) ? BtStatus.SUCCESS : BtStatus.RUNNING;
		}

		BlockPos3i pos = activeScaffoldPos;
		if (pos == null) {
			return BtStatus.SUCCESS;
		}
		if (view.isBlockAirOrReplaceable(pos.x(), pos.y(), pos.z())) {
			pendingDropPos = pos;
			activeScaffoldPos = null;
			return BtStatus.RUNNING;
		}
		if (pos.distanceSqTo(view.x(), view.eyeY(), view.z()) <= BREAK_REACH_SQ) {
			view.motor().stop();
			if (!view.body().focusWorldAction(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)) {
				return BtStatus.RUNNING;
			}
			view.equipBestToolFor(pos.x(), pos.y(), pos.z());
			float perTick = view.destroyProgressPerTick(pos.x(), pos.y(), pos.z());
			if (perTick <= 0.0f) {
				advanceQueue(view);
				return activeScaffoldPos == null ? BtStatus.SUCCESS : BtStatus.RUNNING;
			}
			breakProgress += perTick * dt;
			int stage = Math.min(9, (int) (breakProgress * 10.0f));
			view.showBreakStage(pos.x(), pos.y(), pos.z(), stage);
			view.body().swingHand();
			if (breakProgress >= 1.0f) {
				view.showBreakStage(pos.x(), pos.y(), pos.z(), -1);
				view.breakBlockWithDrops(pos.x(), pos.y(), pos.z());
				pendingDropPos = pos;
				activeScaffoldPos = null;
				breakProgress = 0.0f;
			}
			return BtStatus.RUNNING;
		}

		PathStepStatus nav = view.motor().stepToBlock(
				pos.x(), pos.y(), pos.z(), NAV_REACH, speed, false, true, false);
		if (nav == PathStepStatus.UNREACHABLE) {
			clearState(view);
			view.motor().stop();
			return BtStatus.FAILURE;
		}
		return BtStatus.RUNNING;
	}

	private void advanceQueue(CompanionView view) {
		if (activeScaffoldPos != null) {
			view.showBreakStage(activeScaffoldPos.x(), activeScaffoldPos.y(), activeScaffoldPos.z(), -1);
		}
		breakProgress = 0.0f;
		remaining--;
		if (remaining <= 0) {
			activeScaffoldPos = null;
			view.motor().stop();
			return;
		}
		activeScaffoldPos = view.findSafeScaffoldSourceBlock(6).orElse(null);
		if (activeScaffoldPos == null) {
			view.motor().stop();
		}
	}

	private void clearState(CompanionView view) {
		if (activeScaffoldPos != null) {
			view.showBreakStage(activeScaffoldPos.x(), activeScaffoldPos.y(), activeScaffoldPos.z(), -1);
			activeScaffoldPos = null;
		}
		pendingDropPos = null;
		remaining = 0;
		breakProgress = 0.0f;
		elapsedTicks = 0L;
	}

	@Override
	public void onStop(BtContext ctx) {
		clearState(ctx.companion());
		ctx.companion().motor().stop();
	}
}
