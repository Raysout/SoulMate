package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import net.minecraft.resources.Identifier;

import java.util.Locale;

/**
 * Calm exploration impulse: during quiet moments near base, briefly walks over to inspect an interesting
 * nearby block (campfire, workstation, chest, bed, or flower) using Look-Before-Act, then goes on a long cooldown.
 */
public final class CuriosityImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("curiosity");
	private static final double MAX_OWNER_DIST_SQ = 7.0 * 7.0;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.EXPLORATION;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		if (situation.hostileNearOwner() || situation.raining() || situation.nearbyPoi().isEmpty()) {
			return ImpulseScore.NONE;
		}
		if (!situation.ownerPresent() || situation.ownerDistanceSq() > MAX_OWNER_DIST_SQ) {
			return ImpulseScore.NONE;
		}
		// Gently beats AmbientIdle (0.20) with a generous 20s cooldown so the companion feels alive without pacing
		return ImpulseScore.of(0.42, 24, 400,
				"inspect_" + situation.nearbyPoi().get().kind().name().toLowerCase(Locale.ROOT));
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		PointOfInterest poi = ctx.companion().mind().situation().nearbyPoi().orElse(null);
		return new InspectPoiNode(poi);
	}

	private static final class InspectPoiNode implements BtNode {
		private static final long MOVE_TIMEOUT_TICKS = 80L;
		private static final long INSPECT_TICKS = 36L;

		private final PointOfInterest poi;
		private long startedAt = Long.MIN_VALUE;
		private long arrivedAt = Long.MIN_VALUE;

		InspectPoiNode(PointOfInterest poi) {
			this.poi = poi;
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			if (poi == null) {
				return BtStatus.FAILURE;
			}
			var body = ctx.companion().body();
			var motor = ctx.companion().motor();
			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			}

			BlockPos3i pos = poi.pos();
			double dx = (pos.x() + 0.5) - body.x();
			double dz = (pos.z() + 0.5) - body.z();
			double dy = Math.abs(pos.y() - body.y());
			boolean closeEnough = dx * dx + dz * dz <= 2.3 * 2.3 && dy <= 2.0;

			if (closeEnough) {
				motor.stop();
				body.lookAt(pos.x() + 0.5, pos.y() + 0.6, pos.z() + 0.5);
				if (arrivedAt == Long.MIN_VALUE) {
					arrivedAt = now;
				}
				return (now - arrivedAt >= INSPECT_TICKS) ? BtStatus.SUCCESS : BtStatus.RUNNING;
			}

			if (now - startedAt >= MOVE_TIMEOUT_TICKS) {
				motor.stop();
				return BtStatus.FAILURE;
			}

			PathStepStatus status = motor.stepToBlock(
					pos.x(), pos.y(), pos.z(),
					2.1, 0.95, true, true, false);
			if (status == PathStepStatus.UNREACHABLE) {
				motor.stop();
				return BtStatus.FAILURE;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			startedAt = Long.MIN_VALUE;
			arrivedAt = Long.MIN_VALUE;
			ctx.companion().motor().stop();
		}
	}
}
