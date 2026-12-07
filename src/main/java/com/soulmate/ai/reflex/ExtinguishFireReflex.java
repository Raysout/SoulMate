package com.soulmate.ai.reflex;

import com.soulmate.SoulMateMod;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.tactical.CompanionReflex;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Proactive reflex: when burning and water is within reach, sprints straight into the water to extinguish.
 */
public final class ExtinguishFireReflex implements CompanionReflex {
	public static final Identifier ID = SoulMateMod.id("extinguish_fire");
	private static final int SEARCH_RADIUS = 10;

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 10; }

	@Override
	public boolean shouldTrigger(CompanionView view, long gameTime) {
		return view.isOnFire() && view.findNearestWaterPos(SEARCH_RADIUS).isPresent();
	}

	@Override
	public BtNode createAction(CompanionView view, long gameTime) {
		BlockPos3i initialWater = view.findNearestWaterPos(SEARCH_RADIUS).orElse(null);
		return new SeekWaterNode(initialWater);
	}

	@Override
	public Optional<BtNode> tryTrigger(CompanionView view, long gameTime) {
		if (!view.isOnFire()) {
			return Optional.empty();
		}
		return view.findNearestWaterPos(SEARCH_RADIUS).map(SeekWaterNode::new);
	}

	private static final class SeekWaterNode implements BtNode {
		private static final long MAX_TICKS = 90L;
		private final BlockPos3i waterTarget;
		private long startedAt = Long.MIN_VALUE;

		SeekWaterNode(BlockPos3i waterTarget) {
			this.waterTarget = waterTarget;
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			CompanionView view = ctx.companion();
			if (!view.isOnFire()) {
				view.stopNavigation();
				return BtStatus.SUCCESS;
			}
			if (waterTarget == null) {
				return BtStatus.FAILURE;
			}
			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			} else if (now - startedAt >= MAX_TICKS) {
				view.stopNavigation();
				return BtStatus.FAILURE;
			}
			// Target waterTarget.y() + 1 (eye-level center) with reach 0.85 so A* steps fully INTO the water block
			PathStepStatus status = view.stepAStarToBlock(
					waterTarget.x(), waterTarget.y() + 1, waterTarget.z(),
					0.85, 1.32, false, true, false);
			if (status == PathStepStatus.UNREACHABLE) {
				view.stopNavigation();
				return BtStatus.FAILURE;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			ctx.companion().stopNavigation();
		}
	}
}
