package com.soulmate.feature.tasks;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.ChestCategory;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Set;

/**
 * On-demand order ("Сложить на базу") triggered from OverviewUiTab or commands:
 * walks to the nearest remembered base chest (<= 32 blocks) and deposits surplus items while keeping gear, reserves &amp; gifts.
 */
public final class UnloadToBaseTask {
	public static final Identifier ID = SoulMateMod.id("unload_to_base");

	private UnloadToBaseTask() {
	}

	public static CompanionTaskDefinition definition() {
		return new CompanionTaskDefinition(
				ID,
				"Unload to Base",
				"Store surplus items in the nearest remembered base chest.",
				List.of(),
				Set.of(),
				task -> new UnloadNode());
	}

	private static final class UnloadNode implements BtNode {
		private static final long TIMEOUT_TICKS = 220L;
		private BlockPos3i targetChest;
		private long startedAt = Long.MIN_VALUE;

		@Override
		public BtStatus tick(BtContext ctx) {
			var view = ctx.companion();
			var body = view.body();
			var motor = view.motor();
			long now = ctx.gameTime();

			if (targetChest == null) {
				BlockPos3i origin = new BlockPos3i(body.blockX(), body.blockY(), body.blockZ());
				ChestCategory preferred = view.bag().dominantSurplusCategory();
				targetChest = view.mind().spatialMemory()
						.findBestChestForCategory(preferred, origin, 32.0, now)
						.orElse(null);
				startedAt = now;
				if (targetChest == null) {
					view.social().notifyOwnerLocalized("message.soulmate.task.unload_to_base.no_chest");
					view.orders().failActiveTask("");
					return BtStatus.FAILURE;
				}
			}

			if (now - startedAt > TIMEOUT_TICKS) {
				motor.stop();
				view.orders().failActiveTask("");
				return BtStatus.FAILURE;
			}

			double dx = (targetChest.x() + 0.5) - body.x();
			double dy = (targetChest.y() + 0.5) - body.y();
			double dz = (targetChest.z() + 0.5) - body.z();
			if (dx * dx + dy * dy + dz * dz > 3.2 * 3.2) {
				PathStepStatus step = motor.stepToBlock(
						targetChest.x(), targetChest.y(), targetChest.z(),
						2.8, 1.15, false, false, false);
				if (step == PathStepStatus.UNREACHABLE) {
					view.mind().spatialMemory().blacklistPos(targetChest, 200L, now);
					motor.stop();
					view.orders().failActiveTask("");
					return BtStatus.FAILURE;
				}
				if (step != PathStepStatus.ARRIVED) {
					return BtStatus.RUNNING;
				}
			}

			motor.stop();
			if (!body.focusWorldAction(targetChest.x() + 0.5, targetChest.y() + 0.5, targetChest.z() + 0.5)) {
				return BtStatus.RUNNING;
			}
			body.swingHand();
			int moved = view.bag().depositSurplusToChest(targetChest.x(), targetChest.y(), targetChest.z());
			if (moved > 0) {
				view.mind().recordMemory(MemoryEvent.of(MemoryEventType.CUSTOM, "deposited_to_chest", now, 4));
				view.social().notifyOwnerLocalized("message.soulmate.task.unload_to_base.done", Integer.toString(moved));
				view.orders().completeActiveTask("");
				return BtStatus.SUCCESS;
			}
			view.social().notifyOwnerLocalized("message.soulmate.task.unload_to_base.nothing");
			view.orders().completeActiveTask("");
			return BtStatus.SUCCESS;
		}

		@Override
		public void onStop(BtContext ctx) {
			targetChest = null;
			startedAt = Long.MIN_VALUE;
			ctx.companion().motor().stop();
		}
	}
}
