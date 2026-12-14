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
 * Proactive reflex: when standing directly in the block cell where the owner is aiming to place a block,
 * politely sidesteps 1-2 blocks out of the way so the companion never interferes with building.
 */
public final class YieldToBuilderReflex implements CompanionReflex {
	public static final Identifier ID = SoulMateMod.id("yield_to_builder");

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 40; }

	@Override
	public boolean shouldTrigger(CompanionView view, long gameTime) {
		return view.social().isOwnerOnline()
				&& view.social().isOwnerInSameDimension()
				&& view.isBlockingOwnerBuildAim()
				&& view.findSafeSidestepPos().isPresent();
	}

	@Override
	public BtNode createAction(CompanionView view, long gameTime) {
		BlockPos3i sidestep = view.findSafeSidestepPos().orElse(null);
		return new SidestepNode(sidestep);
	}

	@Override
	public Optional<BtNode> tryTrigger(CompanionView view, long gameTime) {
		if (!view.social().isOwnerOnline() || !view.social().isOwnerInSameDimension() || !view.isBlockingOwnerBuildAim()) {
			return Optional.empty();
		}
		return view.findSafeSidestepPos().map(SidestepNode::new);
	}

	private static final class SidestepNode implements BtNode {
		private static final long MAX_TICKS = 40L;
		private final BlockPos3i dest;
		private long startedAt = Long.MIN_VALUE;

		SidestepNode(BlockPos3i dest) {
			this.dest = dest;
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			CompanionView view = ctx.companion();
			if (dest == null) {
				return BtStatus.FAILURE;
			}
			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			} else if (now - startedAt >= MAX_TICKS) {
				view.motor().stop();
				return BtStatus.SUCCESS;
			}
			double dx = (dest.x() + 0.5) - view.x();
			double dz = (dest.z() + 0.5) - view.z();
			if (dx * dx + dz * dz <= 0.65 * 0.65 && !view.isBlockingOwnerBuildAim()) {
				view.motor().stop();
				view.body().lookAt(view.social().ownerX(), view.social().ownerEyeY(), view.social().ownerZ());
				return BtStatus.SUCCESS;
			}
			// Target dest.y() + 1 (eye-level center) with reach 0.85 so A* walks cleanly onto the sidestep cell
			PathStepStatus status = view.motor().stepToBlock(
					dest.x(), dest.y() + 1, dest.z(), 0.85, 1.15, false, true, false);
			if (status == PathStepStatus.ARRIVED || status == PathStepStatus.UNREACHABLE) {
				view.motor().stop();
				return BtStatus.SUCCESS;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			ctx.companion().motor().stop();
		}
	}
}
