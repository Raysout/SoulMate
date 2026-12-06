package com.soulmate.api.pathing;

import com.soulmate.api.bt.BlockPos3i;

import java.util.Objects;

/**
 * One explicit, self-documenting navigation action in a 3D A* path.
 */
public record MoveStep(
		int x,
		int y,
		int z,
		Kind kind,
		BlockPos3i interactPos,
		BlockPos3i secondaryPos) {

	public enum Kind {
		WALK,
		DIAGONAL,
		STEP_UP,
		DROP_DOWN,
		JUMP_GAP,
		SWIM,
		CLIMB,
		OPEN_DOOR,
		OPEN_GATE,
		ACTIVATE_DOOR,
		PLACE_BRIDGE,
		PILLAR_UP,
		BREAK_WALK,
		DESCEND_BREAK
	}

	public MoveStep {
		Objects.requireNonNull(kind, "kind");
	}

	public BlockPos3i pos() {
		return new BlockPos3i(x, y, z);
	}

	public static MoveStep simple(int x, int y, int z, Kind kind) {
		return new MoveStep(x, y, z, kind, null, null);
	}

	public static MoveStep withInteract(int x, int y, int z, Kind kind, BlockPos3i interactPos) {
		return new MoveStep(x, y, z, kind, interactPos, null);
	}

	public static MoveStep withTwoTargets(
			int x, int y, int z, Kind kind, BlockPos3i interactPos, BlockPos3i secondaryPos) {
		return new MoveStep(x, y, z, kind, interactPos, secondaryPos);
	}
}
