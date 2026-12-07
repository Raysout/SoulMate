package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionStance;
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

import java.util.Optional;

/**
 * Cooperative transport impulse: when the owner boards a Boat (with a free second seat) or a Minecart
 * (with an empty Minecart nearby), the companion walks to the vehicle via 3D A* and mounts it,
 * automatically dismounting as soon as the owner gets out or combat erupts.
 */
public final class RideVehicleWithOwnerImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("ride_vehicle");
	private static final long BOARD_TIMEOUT_TICKS = 140L;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.SOCIAL;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		var view = ctx.companion();
		var body = view.body();

		if (!situation.ownerPresent() || situation.hostileNearOwner() || view.mind().stance() == CompanionStance.STAY) {
			if (body.isRidingVehicle()) {
				body.dismountVehicle();
			}
			return ImpulseScore.NONE;
		}

		if (!body.isOwnerRidingVehicle()) {
			if (body.isRidingVehicle()) {
				body.dismountVehicle();
			}
			return ImpulseScore.NONE;
		}

		if (body.isRidingVehicle()) {
			return ImpulseScore.of(0.76, 15, 20, "riding_with_owner");
		}
		if (body.findCoopVehiclePos().isPresent()) {
			return ImpulseScore.of(0.76, 15, 20, "boarding_coop_vehicle");
		}
		return ImpulseScore.NONE;
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new RideVehicleNode();
	}

	private static final class RideVehicleNode implements BtNode {
		private long startedBoardTick = Long.MIN_VALUE;
		private boolean recordedBoard = false;

		@Override
		public BtStatus tick(BtContext ctx) {
			var view = ctx.companion();
			var body = view.body();
			var motor = view.motor();
			var situation = view.mind().situation();
			long now = ctx.gameTime();

			if (!situation.ownerPresent() || situation.hostileNearOwner() || !body.isOwnerRidingVehicle()) {
				if (body.isRidingVehicle()) {
					body.dismountVehicle();
				}
				motor.stop();
				return BtStatus.SUCCESS;
			}

			if (body.isRidingVehicle()) {
				motor.stop();
				startedBoardTick = Long.MIN_VALUE;
				return BtStatus.RUNNING;
			}

			if (startedBoardTick == Long.MIN_VALUE) {
				startedBoardTick = now;
			} else if (now - startedBoardTick > BOARD_TIMEOUT_TICKS) {
				motor.stop();
				return BtStatus.FAILURE;
			}

			Optional<BlockPos3i> vehiclePosOpt = body.findCoopVehiclePos();
			if (vehiclePosOpt.isEmpty()) {
				motor.stop();
				return BtStatus.FAILURE;
			}
			BlockPos3i vPos = vehiclePosOpt.get();
			double dx = (vPos.x() + 0.5) - body.x();
			double dy = (vPos.y() + 0.5) - body.y();
			double dz = (vPos.z() + 0.5) - body.z();
			if (dx * dx + dy * dy + dz * dz <= 4.0 * 4.0) {
				motor.stop();
				if (body.mountCoopVehicle()) {
					if (!recordedBoard) {
						recordedBoard = true;
						view.mind().recordMemory(MemoryEvent.of(MemoryEventType.CUSTOM, "boarded_vehicle", now, 4));
					}
					return BtStatus.RUNNING;
				}
			}

			PathStepStatus step = motor.stepToBlock(
					vPos.x(), vPos.y(), vPos.z(), 2.6, 1.22, false, false, false);
			if (step == PathStepStatus.UNREACHABLE) {
				motor.stop();
				return BtStatus.FAILURE;
			}
			return BtStatus.RUNNING;
		}

		@Override
		public void onStop(BtContext ctx) {
			var body = ctx.companion().body();
			if (body.isRidingVehicle()) {
				body.dismountVehicle();
			}
			ctx.companion().motor().stop();
			startedBoardTick = Long.MIN_VALUE;
			recordedBoard = false;
		}
	}
}
