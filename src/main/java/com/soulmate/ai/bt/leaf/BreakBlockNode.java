package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.bt.MemoryKey;

import java.util.Optional;

/**
 * Atomic BT leaf: breaks the block stored at {@code targetKey} using realistic delta-time progress,
 * automatic tool selection, tool-tier harvestability checks, cracking stages, and proper LootTable drops.
 */
public final class BreakBlockNode implements BtNode {
	private final MemoryKey<BlockPos3i> targetKey;
	private final boolean requireHarvestableTool;
	private final boolean allowThroughLeaves;

	private BlockPos3i activePos;
	private float progress = 0.0f;

	public BreakBlockNode(MemoryKey<BlockPos3i> targetKey, boolean requireHarvestableTool) {
		this(targetKey, requireHarvestableTool, false);
	}

	public BreakBlockNode(MemoryKey<BlockPos3i> targetKey, boolean requireHarvestableTool, boolean allowThroughLeaves) {
		this.targetKey = targetKey;
		this.requireHarvestableTool = requireHarvestableTool;
		this.allowThroughLeaves = allowThroughLeaves;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		Optional<BlockPos3i> targetOpt = ctx.blackboard().get(targetKey, ctx.gameTime());
		if (targetOpt.isEmpty()) {
			clearCracks(view);
			return BtStatus.FAILURE;
		}
		BlockPos3i pos = targetOpt.get();
		if (view.isBlockAirOrReplaceable(pos.x(), pos.y(), pos.z())) {
			clearCracks(view);
			return BtStatus.SUCCESS;
		}
		if (!view.hasLineOfSightToBlock(pos.x(), pos.y(), pos.z(), allowThroughLeaves)) {
			clearCracks(view);
			return BtStatus.FAILURE;
		}

		if (!pos.equals(activePos)) {
			clearCracks(view);
			activePos = pos;
			progress = 0.0f;
			view.equipBestToolFor(pos.x(), pos.y(), pos.z());
		}

		if (requireHarvestableTool && !view.canHarvestBlock(pos.x(), pos.y(), pos.z())) {
			clearCracks(view);
			return BtStatus.FAILURE;
		}

		float perTick = view.destroyProgressPerTick(pos.x(), pos.y(), pos.z());
		if (perTick <= 0.0f) {
			clearCracks(view);
			return BtStatus.FAILURE;
		}

		// Kernel rule: always turn head & body to face the block before swinging/breaking (never mine behind back)
		var body = view.body();
		var world = view.world();
		if (!body.focusWorldAction(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)) {
			return BtStatus.RUNNING;
		}
		body.swingHand();

		// Delta-time safe under throttled BT runner ticks
		progress += perTick * ctx.deltaTicks();
		if (progress >= 1.0f) {
			world.showBreakStage(pos.x(), pos.y(), pos.z(), -1);
			boolean broken = world.breakBlockWithDrops(pos.x(), pos.y(), pos.z());
			activePos = null;
			progress = 0.0f;
			return broken ? BtStatus.SUCCESS : BtStatus.FAILURE;
		}

		int stage = Math.min(9, Math.max(0, (int) (progress * 10.0f)));
		world.showBreakStage(pos.x(), pos.y(), pos.z(), stage);
		return BtStatus.RUNNING;
	}

	private void clearCracks(CompanionView view) {
		if (activePos != null) {
			view.showBreakStage(activePos.x(), activePos.y(), activePos.z(), -1);
			activePos = null;
		}
		progress = 0.0f;
	}

	@Override
	public void onStop(BtContext ctx) {
		clearCracks(ctx.companion());
	}
}
