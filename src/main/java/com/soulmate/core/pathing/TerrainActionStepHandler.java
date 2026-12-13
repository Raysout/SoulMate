package com.soulmate.core.pathing;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.core.brain.GazeController;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.world.WorldInteractionService;
import com.soulmate.core.world.WorldPermissionService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Handles terrain-modifying A* steps: PLACE_BRIDGE, canopy-aware PILLAR_UP, BREAK_WALK, and DESCEND_BREAK.
 * Owns block-break crack progress and coordinates with {@link ScaffoldTracker} and {@link GazeController}.
 */
final class TerrainActionStepHandler {
	private final CompanionEntity companion;
	private final ScaffoldTracker scaffolds;
	private final TravelStepHandler travelHandler;

	private BlockPos activeBreakPos;
	private float breakProgress = 0.0f;
	private long lastBreakFinishedTick = 0L;

	TerrainActionStepHandler(
			CompanionEntity companion, ScaffoldTracker scaffolds, TravelStepHandler travelHandler) {
		this.companion = companion;
		this.scaffolds = scaffolds;
		this.travelHandler = travelHandler;
	}

	boolean isActivelyBreaking() {
		return activeBreakPos != null;
	}

	long lastBreakFinishedTick() {
		return lastBreakFinishedTick;
	}

	void clearBreakState() {
		if (activeBreakPos != null && companion.level() instanceof ServerLevel level) {
			level.destroyBlockProgress(companion.getId(), activeBreakPos, -1);
		}
		activeBreakPos = null;
		breakProgress = 0.0f;
	}

	AStarPathExecutor.ExecState execute(ServerLevel level, MoveStep step, double moveSpeed, long now) {
		double tx = step.x() + 0.5, ty = step.y(), tz = step.z() + 0.5;
		return switch (step.kind()) {
			case PLACE_BRIDGE -> executePlaceBridge(level, step, tx, ty, tz, moveSpeed, now);
			case PILLAR_UP -> executePillarUp(level, step, tx, ty, tz, moveSpeed, now);
			case BREAK_WALK -> executeBreakWalk(level, step, tx, ty, tz, moveSpeed);
			case DESCEND_BREAK -> executeDescendBreak(level, step, tx, tz, moveSpeed);
			default -> AStarPathExecutor.ExecState.EXECUTING;
		};
	}

	boolean isActionPending(ServerLevel level, MoveStep step) {
		return switch (step.kind()) {
			case BREAK_WALK -> resolveNextBreakTarget(level, step) != null;
			case DESCEND_BREAK -> step.interactPos() != null
					&& !level.getBlockState(toBlockPos(step.interactPos()))
							.getCollisionShape(level, toBlockPos(step.interactPos())).isEmpty();
			case PILLAR_UP -> (step.secondaryPos() != null
					&& !level.getBlockState(toBlockPos(step.secondaryPos()))
							.getCollisionShape(level, toBlockPos(step.secondaryPos())).isEmpty())
					|| (step.interactPos() != null
							&& level.getBlockState(toBlockPos(step.interactPos()))
									.getCollisionShape(level, toBlockPos(step.interactPos())).isEmpty());
			case PLACE_BRIDGE -> step.interactPos() != null
					&& level.getBlockState(toBlockPos(step.interactPos()))
							.getCollisionShape(level, toBlockPos(step.interactPos())).isEmpty();
			default -> false;
		};
	}

	private AStarPathExecutor.ExecState executePlaceBridge(
			ServerLevel level, MoveStep step, double tx, double ty, double tz, double moveSpeed, long now) {
		if (step.interactPos() != null) {
			BlockPos placePos = toBlockPos(step.interactPos());
			if (level.getBlockState(placePos).getCollisionShape(level, placePos).isEmpty()) {
				// Look down at the exact bridge placement spot before placing
				if (!companion.brain().gaze().focusAndAim(
						placePos.getX() + 0.5, placePos.getY() + 0.5, placePos.getZ() + 0.5, 6L, now)) {
					return AStarPathExecutor.ExecState.EXECUTING;
				}
				if (!placeBlockFromBag(level, placePos, now)) {
					return AStarPathExecutor.ExecState.NEEDS_REPLAN;
				}
			}
		}
		companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		return AStarPathExecutor.ExecState.EXECUTING;
	}

	private AStarPathExecutor.ExecState executePillarUp(
			ServerLevel level, MoveStep step, double tx, double ty, double tz, double moveSpeed, long now) {
		if (step.interactPos() == null) {
			return AStarPathExecutor.ExecState.COMPLETED;
		}
		if (step.secondaryPos() != null) {
			BlockPos overheadPos = toBlockPos(step.secondaryPos());
			if (!level.getBlockState(overheadPos).getCollisionShape(level, overheadPos).isEmpty()) {
				AStarPathExecutor.ExecState overheadBreak = breakSingleTarget(level, overheadPos, false);
				if (overheadBreak != AStarPathExecutor.ExecState.COMPLETED) {
					return overheadBreak;
				}
			}
		}
		BlockPos underPos = toBlockPos(step.interactPos());
		double cx = underPos.getX() + 0.5, cz = underPos.getZ() + 0.5;
		if (level.getBlockState(underPos).getCollisionShape(level, underPos).isEmpty()) {
			double hSq = (cx - companion.getX()) * (cx - companion.getX())
					+ (cz - companion.getZ()) * (cz - companion.getZ());
			if (hSq > 0.30 * 0.30 && companion.onGround()) {
				companion.getMoveControl().setWantedPosition(cx, companion.getY(), cz, moveSpeed);
				return AStarPathExecutor.ExecState.EXECUTING;
			}
			// Look down toward feet where the pillar block will be placed (like a player pillaring up)
			if (companion.getY() < underPos.getY() + 0.96) {
				if (companion.onGround()) {
					// Tilt gaze downward toward feet before jumping to pillar
					if (!companion.brain().gaze().focusAndAim(cx, underPos.getY() + 0.5, cz, 6L, now)) {
						return AStarPathExecutor.ExecState.EXECUTING;
					}
					companion.getJumpControl().jump();
					companion.setDeltaMovement(0.0, 0.44, 0.0);
				} else {
					companion.brain().gaze().request(
							GazeController.Priority.WORLD_ACTION, cx, underPos.getY() + 0.5, cz, 4L, now);
					Vec3 vel = companion.getDeltaMovement();
					companion.setDeltaMovement(
							TravelStepHandler.clamp((cx - companion.getX()) * 0.35, -0.12, 0.12),
							vel.y,
							TravelStepHandler.clamp((cz - companion.getZ()) * 0.35, -0.12, 0.12));
				}
				return AStarPathExecutor.ExecState.EXECUTING;
			}
			if (!placeBlockFromBag(level, underPos, now)) {
				return AStarPathExecutor.ExecState.NEEDS_REPLAN;
			}
			if (companion.getY() < underPos.getY() + 1.01) {
				companion.setPos(cx, underPos.getY() + 1.01, cz);
			}
			companion.setDeltaMovement(0.0, Math.min(companion.getDeltaMovement().y, 0.0), 0.0);
		}
		companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		return AStarPathExecutor.ExecState.EXECUTING;
	}

	private AStarPathExecutor.ExecState executeBreakWalk(
			ServerLevel level, MoveStep step, double tx, double ty, double tz, double moveSpeed) {
		BlockPos target = resolveNextBreakTarget(level, step);
		if (target != null) {
			AStarPathExecutor.ExecState st = breakSingleTarget(level, target, false);
			if (st != AStarPathExecutor.ExecState.COMPLETED) {
				return st;
			}
		}
		clearBreakState();
		if (ty > companion.getY() + 0.25) {
			travelHandler.steerStepUp(tx, ty, tz, moveSpeed);
		} else {
			companion.getMoveControl().setWantedPosition(tx, ty, tz, moveSpeed);
		}
		return AStarPathExecutor.ExecState.EXECUTING;
	}

	private AStarPathExecutor.ExecState executeDescendBreak(
			ServerLevel level, MoveStep step, double tx, double tz, double moveSpeed) {
		if (step.interactPos() == null) {
			return AStarPathExecutor.ExecState.COMPLETED;
		}
		BlockPos floorPos = toBlockPos(step.interactPos());
		if (!level.getBlockState(floorPos).getCollisionShape(level, floorPos).isEmpty()) {
			if (isAnyPlayerStandingOn(level, floorPos)) {
				return AStarPathExecutor.ExecState.NEEDS_REPLAN;
			}
			double cx = floorPos.getX() + 0.5, cz = floorPos.getZ() + 0.5;
			double hSq = (cx - companion.getX()) * (cx - companion.getX())
					+ (cz - companion.getZ()) * (cz - companion.getZ());
			if (hSq > 0.30 * 0.30 && companion.onGround()) {
				companion.getMoveControl().setWantedPosition(cx, companion.getY(), cz, moveSpeed);
				return AStarPathExecutor.ExecState.EXECUTING;
			}
			Vec3 vel = companion.getDeltaMovement();
			companion.setDeltaMovement(
					TravelStepHandler.clamp((cx - companion.getX()) * 0.30, -0.08, 0.08),
					vel.y,
					TravelStepHandler.clamp((cz - companion.getZ()) * 0.30, -0.08, 0.08));
			AStarPathExecutor.ExecState breakState = breakSingleTarget(level, floorPos, true);
			if (breakState != AStarPathExecutor.ExecState.COMPLETED) {
				return breakState;
			}
		}
		Vec3 vel = companion.getDeltaMovement();
		companion.setDeltaMovement(
				TravelStepHandler.clamp((tx - companion.getX()) * 0.25, -0.08, 0.08),
				vel.y,
				TravelStepHandler.clamp((tz - companion.getZ()) * 0.25, -0.08, 0.08));
		return AStarPathExecutor.ExecState.EXECUTING;
	}

	private AStarPathExecutor.ExecState breakSingleTarget(ServerLevel level, BlockPos target, boolean lookOffsetForward) {
		if (level.getBlockState(target).getCollisionShape(level, target).isEmpty()) {
			clearBreakState();
			return AStarPathExecutor.ExecState.COMPLETED;
		}
		if (!target.equals(activeBreakPos)) {
			clearBreakState();
			activeBreakPos = target;
			breakProgress = 0.0f;
			companion.inventory().equipBestToolFor(companion, level.getBlockState(target));
		}
		float perTick = companion.asView().destroyProgressPerTick(target.getX(), target.getY(), target.getZ());
		if (perTick <= 0.0f) {
			clearBreakState();
			return AStarPathExecutor.ExecState.NEEDS_REPLAN;
		}
		double gazeX;
		double gazeY;
		double gazeZ;
		if (lookOffsetForward) {
			double yawRad = Math.toRadians(companion.getYHeadRot());
			gazeX = target.getX() + 0.5 - Math.sin(yawRad) * 0.30;
			gazeY = target.getY() + 0.90;
			gazeZ = target.getZ() + 0.5 + Math.cos(yawRad) * 0.30;
		} else {
			gazeX = target.getX() + 0.5;
			gazeY = target.getY() + 0.5;
			gazeZ = target.getZ() + 0.5;
		}
		if (!companion.brain().gaze().focusAndAim(gazeX, gazeY, gazeZ, 4L, level.getGameTime())) {
			return AStarPathExecutor.ExecState.EXECUTING;
		}
		companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		breakProgress += perTick;
		if (breakProgress >= 1.0f) {
			level.destroyBlockProgress(companion.getId(), target, -1);
			WorldInteractionService.breakBlockWithDrops(companion, level, target);
			scaffolds.remove(target);
			WorldInteractionService.pickupNearbyItems(companion, level, 1.8, false);
			activeBreakPos = null;
			breakProgress = 0.0f;
			lastBreakFinishedTick = level.getGameTime();
			return AStarPathExecutor.ExecState.EXECUTING;
		}
		int stage = Math.min(9, Math.max(0, (int) (breakProgress * 10.0f)));
		level.destroyBlockProgress(companion.getId(), target, stage);
		return AStarPathExecutor.ExecState.EXECUTING;
	}

	private boolean placeBlockFromBag(ServerLevel level, BlockPos pos, long gameTime) {
		if (!WorldPermissionService.canPlaceBlock(companion, level, pos)) {
			return false;
		}
		Optional<BlockState> blockOpt = companion.inventory().consumePlaceableBlock(companion);
		if (blockOpt.isEmpty()) {
			return false;
		}
		companion.brain().gaze().request(
				GazeController.Priority.WORLD_ACTION,
				pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
				6L, gameTime);
		BlockState placed = blockOpt.get();
		level.setBlock(pos, placed, Block.UPDATE_ALL);
		level.playSound(null, pos, placed.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8f, 1.0f);
		companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		scaffolds.recordPlaced(pos, gameTime);
		return true;
	}

	private static BlockPos resolveNextBreakTarget(ServerLevel level, MoveStep step) {
		if (step.interactPos() != null) {
			BlockPos p1 = toBlockPos(step.interactPos());
			if (!level.getBlockState(p1).getCollisionShape(level, p1).isEmpty()) return p1;
		}
		if (step.secondaryPos() != null) {
			BlockPos p2 = toBlockPos(step.secondaryPos());
			if (!level.getBlockState(p2).getCollisionShape(level, p2).isEmpty()) return p2;
		}
		return null;
	}

	private static boolean isAnyPlayerStandingOn(ServerLevel level, BlockPos blockPos) {
		AABB topBox = new AABB(blockPos).expandTowards(0.0, 1.0, 0.0);
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.getBoundingBox().intersects(topBox)) return true;
		}
		return false;
	}

	private static BlockPos toBlockPos(BlockPos3i p) {
		return new BlockPos(p.x(), p.y(), p.z());
	}
}
