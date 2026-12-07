package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import net.minecraft.resources.Identifier;

/**
 * Environmental comfort impulse: when it is raining and the companion is exposed to the sky,
 * steps under a nearby roof/overhang close to the owner (yielding immediately if the owner walks away).
 */
public final class ShelterImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("shelter_from_rain");
	private static final double MAX_OWNER_DIST_SQ = 10.0 * 10.0;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.COMFORT;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		if (!situation.raining() || situation.underRoof() || situation.hostileNearOwner()) {
			return ImpulseScore.NONE;
		}
		if (situation.nearbyShelter().isEmpty()) {
			return ImpulseScore.NONE;
		}
		if (situation.ownerPresent() && situation.ownerDistanceSq() > MAX_OWNER_DIST_SQ) {
			return ImpulseScore.NONE;
		}
		// Scores above AmbientIdle (0.20) yet below FollowOwner (0.68+) so the companion never abandons a moving owner
		return ImpulseScore.of(0.58, 24, 120, "rain_shelter");
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		BlockPos3i target = ctx.companion().mind().situation().nearbyShelter().orElse(null);
		return new MoveToShelterNode(target);
	}

	private static final class MoveToShelterNode implements BtNode {
		private static final long TIMEOUT_TICKS = 100L;
		private final BlockPos3i shelterPos;
		private long startedAt = Long.MIN_VALUE;

		MoveToShelterNode(BlockPos3i shelterPos) {
			this.shelterPos = shelterPos;
		}

		@Override
		public BtStatus tick(BtContext ctx) {
			if (shelterPos == null) {
				return BtStatus.FAILURE;
			}
			var body = ctx.companion().body();
			var motor = ctx.companion().motor();
			var mind = ctx.companion().mind();

			long now = ctx.gameTime();
			if (startedAt == Long.MIN_VALUE) {
				startedAt = now;
			} else if (now - startedAt >= TIMEOUT_TICKS) {
				motor.stop();
				return BtStatus.FAILURE;
			}

			double dx = (shelterPos.x() + 0.5) - body.x();
			double dz = (shelterPos.z() + 0.5) - body.z();
			if ((dx * dx + dz * dz <= 0.85 * 0.85 && Math.abs(shelterPos.y() - body.y()) <= 1.2)
					|| mind.situation().underRoof()) {
				motor.stop();
				body.emitEmote(CompanionEmote.RELIEF);
				mind.adjustMood(0.04f);
				mind.recordMemory(MemoryEvent.of(
						MemoryEventType.SHELTERED_FROM_RAIN,
						"found_roof",
						now,
						4));
				return BtStatus.SUCCESS;
			}

			// Target shelterPos.y() + 1 (eye-level center) so reach 0.95 matches the companion's eye height cleanly
			PathStepStatus status = motor.stepToBlock(
					shelterPos.x(), shelterPos.y() + 1, shelterPos.z(),
					0.95, 1.08, false, true, false);
			if (status == PathStepStatus.UNREACHABLE) {
				motor.stop();
				return BtStatus.FAILURE;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			startedAt = Long.MIN_VALUE;
			ctx.companion().motor().stop();
		}
	}
}
