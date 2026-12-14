package com.soulmate.ai.reflex;

import com.soulmate.SoulMateMod;
import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.tactical.CompanionReflex;
import net.minecraft.resources.Identifier;

/**
 * Proactive reflex: when idle (no active task/request) and trapped in a walled pit or enclosure near the owner,
 * automatically escapes using 3D A* terrain capabilities (stair-digging / pillaring).
 */
public final class EscapeEnclosureReflex implements CompanionReflex {
	public static final Identifier ID = SoulMateMod.id("escape_enclosure");
	private static final double MAX_OWNER_DIST_SQ = 24.0 * 24.0;

	@Override public Identifier id() { return ID; }
	@Override public int priority() { return 60; }

	@Override
	public boolean shouldTrigger(CompanionView view, long gameTime) {
		return view.orders().activeTask().isEmpty()
				&& view.orders().activeRequest().isEmpty()
				&& view.social().isOwnerOnline()
				&& view.social().isOwnerInSameDimension()
				&& view.social().distanceToOwnerSq() <= MAX_OWNER_DIST_SQ
				&& view.isEnclosedInPitOrBox();
	}

	@Override
	public BtNode createAction(CompanionView view, long gameTime) {
		return new EscapeNode();
	}

	private static final class EscapeNode implements BtNode {
		private static final long MAX_TICKS = 140L;
		private long startedAt = Long.MIN_VALUE;

		@Override
		public BtStatus tick(BtContext ctx) {
			CompanionView view = ctx.companion();
			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			} else if (now - startedAt >= MAX_TICKS) {
				view.motor().stop();
				return BtStatus.FAILURE;
			}
			// Never cancel an active escape path mid-jump (when isEnclosedInPitOrBox() temporarily returns false in air)
			if (!view.motor().isNavigating()) {
				if (!view.isEnclosedInPitOrBox()) {
					return BtStatus.SUCCESS;
				}
				if (!view.motor().navigateToOwner(1.12)) {
					return BtStatus.FAILURE;
				}
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			ctx.companion().motor().stop();
		}
	}
}
