package com.soulmate.core.pathing;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Handles OPEN_DOOR, OPEN_GATE, ACTIVATE_DOOR (buttons/levers), and automatic close-behind timers.
 */
final class DoorGateStepHandler {
	private enum CloseKind { WOODEN_DOOR, FENCE_GATE, LEVER }

	private record PendingClose(BlockPos actionPos, BlockPos clearancePos, CloseKind kind, long openedAtTick) {}

	private static final double CLOSE_CLEAR_DIST_SQ = 1.55 * 1.55;
	private static final long CLOSE_SAFETY_TIMEOUT_TICKS = 80L;

	private final CompanionEntity companion;
	private final List<PendingClose> pendingCloses = new ArrayList<>(4);

	DoorGateStepHandler(CompanionEntity companion) {
		this.companion = companion;
	}

	void execute(ServerLevel level, MoveStep step, double moveSpeed, long now) {
		double tx = step.x() + 0.5, ty = step.y(), tz = step.z() + 0.5;
		switch (step.kind()) {
			case OPEN_DOOR -> {
				if (step.interactPos() != null) {
					openWoodenDoor(level, toBlockPos(step.interactPos()), now);
				}
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
			}
			case OPEN_GATE -> {
				if (step.interactPos() != null) {
					openFenceGate(level, toBlockPos(step.interactPos()), now);
				}
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
			}
			case ACTIVATE_DOOR -> {
				if (step.interactPos() != null && step.secondaryPos() != null) {
					BlockPos actPos = toBlockPos(step.interactPos());
					BlockPos doorPos = toBlockPos(step.secondaryPos());
					if (!isDoorOpen(level, doorPos)) {
						if (companion.distanceToSqr(actPos.getX() + 0.5, actPos.getY() + 0.5, actPos.getZ() + 0.5) > 10.24) {
							companion.getMoveControl().setWantedPosition(
									actPos.getX() + 0.5, companion.getY(), actPos.getZ() + 0.5, moveSpeed);
							return;
						}
						activateRedstoneForDoor(level, actPos, doorPos, now);
					}
				}
				companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
			}
			default -> {}
		}
	}

	boolean isActionPending(ServerLevel level, MoveStep step) {
		return switch (step.kind()) {
			case OPEN_DOOR -> step.interactPos() != null && !isDoorOpen(level, toBlockPos(step.interactPos()));
			case OPEN_GATE -> step.interactPos() != null && !isGateOpen(level, toBlockPos(step.interactPos()));
			case ACTIVATE_DOOR -> step.secondaryPos() != null && !isDoorOpen(level, toBlockPos(step.secondaryPos()));
			default -> false;
		};
	}

	void tickPendingCloses(ServerLevel level, long now) {
		if (pendingCloses.isEmpty()) {
			return;
		}
		Iterator<PendingClose> it = pendingCloses.iterator();
		while (it.hasNext()) {
			PendingClose pc = it.next();
			long age = now - pc.openedAtTick();
			if (age < 8L) {
				continue;
			}
			Vec3 clearCenter = Vec3.atCenterOf(pc.clearancePos());
			double dx = companion.getX() - clearCenter.x;
			double dz = companion.getZ() - clearCenter.z;
			boolean clearOfDoorway = (dx * dx + dz * dz) >= CLOSE_CLEAR_DIST_SQ;
			if (!clearOfDoorway && age < CLOSE_SAFETY_TIMEOUT_TICKS) {
				continue;
			}
			closeNow(level, pc);
			it.remove();
		}
	}

	private void openWoodenDoor(ServerLevel level, BlockPos doorPos, long now) {
		BlockState state = level.getBlockState(doorPos);
		if (state.getBlock() instanceof DoorBlock door && !door.isOpen(state)) {
			door.setOpen(companion, level, state, doorPos, true);
			companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			registerPendingClose(new PendingClose(doorPos, doorPos, CloseKind.WOODEN_DOOR, now));
		}
	}

	private void openFenceGate(ServerLevel level, BlockPos gatePos, long now) {
		BlockState state = level.getBlockState(gatePos);
		if (state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN)) {
			level.setBlock(gatePos, state.setValue(FenceGateBlock.OPEN, true), Block.UPDATE_ALL);
			level.gameEvent(companion, GameEvent.BLOCK_OPEN, gatePos);
			companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			registerPendingClose(new PendingClose(gatePos, gatePos, CloseKind.FENCE_GATE, now));
		}
	}

	private void activateRedstoneForDoor(ServerLevel level, BlockPos actPos, BlockPos doorPos, long now) {
		BlockState state = level.getBlockState(actPos);
		if (state.getBlock() instanceof ButtonBlock button) {
			if (!state.getValue(ButtonBlock.POWERED)) {
				button.press(state, level, actPos, null);
				companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			}
		} else if (state.getBlock() instanceof LeverBlock lever) {
			if (!state.getValue(LeverBlock.POWERED)) {
				lever.pull(state, level, actPos, null);
				companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
				registerPendingClose(new PendingClose(actPos, doorPos, CloseKind.LEVER, now));
			}
		}
	}

	private void closeNow(ServerLevel level, PendingClose pc) {
		BlockState state = level.getBlockState(pc.actionPos());
		switch (pc.kind()) {
			case WOODEN_DOOR -> {
				if (state.getBlock() instanceof DoorBlock door && door.isOpen(state)) {
					door.setOpen(companion, level, state, pc.actionPos(), false);
				}
			}
			case FENCE_GATE -> {
				if (state.getBlock() instanceof FenceGateBlock && state.getValue(FenceGateBlock.OPEN)) {
					level.setBlock(pc.actionPos(), state.setValue(FenceGateBlock.OPEN, false), Block.UPDATE_ALL);
					level.gameEvent(companion, GameEvent.BLOCK_CLOSE, pc.actionPos());
				}
			}
			case LEVER -> {
				if (state.getBlock() instanceof LeverBlock lever && state.getValue(LeverBlock.POWERED)) {
					lever.pull(state, level, pc.actionPos(), null);
				}
			}
		}
	}

	private void registerPendingClose(PendingClose entry) {
		for (int i = 0; i < pendingCloses.size(); i++) {
			if (pendingCloses.get(i).actionPos().equals(entry.actionPos())) {
				return;
			}
		}
		pendingCloses.add(entry);
	}

	private static boolean isDoorOpen(ServerLevel level, BlockPos doorPos) {
		BlockState st = level.getBlockState(doorPos);
		return !(st.getBlock() instanceof DoorBlock door) || door.isOpen(st);
	}

	private static boolean isGateOpen(ServerLevel level, BlockPos gatePos) {
		BlockState st = level.getBlockState(gatePos);
		return !(st.getBlock() instanceof FenceGateBlock) || st.getValue(FenceGateBlock.OPEN);
	}

	private static BlockPos toBlockPos(BlockPos3i p) {
		return new BlockPos(p.x(), p.y(), p.z());
	}
}
