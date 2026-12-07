package com.soulmate.core.world;

import com.soulmate.ai.tactical.PersonalSpaceSolver;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Lightweight perception probes powering proactive reflexes:
 * fire/water lookup, builder-aim collision detection, safe sidestepping, and enclosure detection.
 */
public final class ReflexPerceptionService {
	private static final int[] CARDINAL_DX = {1, -1, 0, 0};
	private static final int[] CARDINAL_DZ = {0, 0, 1, -1};
	private static final int[][] SIDESTEP_OFFSETS = {
			{1, 0}, {-1, 0}, {0, 1}, {0, -1},
			{2, 0}, {-2, 0}, {0, 2}, {0, -2},
			{1, 1}, {1, -1}, {-1, 1}, {-1, -1}
	};

	private ReflexPerceptionService() {
	}

	public static Optional<BlockPos3i> findNearestWaterPos(CompanionEntity entity, ServerLevel level, int radius) {
		int r = Math.max(2, Math.min(10, radius));
		int bx = entity.getBlockX(), by = entity.getBlockY(), bz = entity.getBlockZ();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
		BlockPos3i best = null;
		double bestDistSq = Double.POSITIVE_INFINITY;
		for (int dy = -2; dy <= 2; dy++) {
			int y = by + dy;
			if (y <= level.getMinY() || y >= level.getMaxY() - 2) {
				continue;
			}
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					pos.set(bx + dx, y, bz + dz);
					if (!level.isLoaded(pos) || !level.getFluidState(pos).is(FluidTags.WATER)) {
						continue;
					}
					above.set(pos.getX(), y + 1, pos.getZ());
					if (!level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
						continue;
					}
					double dSq = entity.distanceToSqr(pos.getX() + 0.5, y + 0.5, pos.getZ() + 0.5);
					if (dSq < bestDistSq) {
						bestDistSq = dSq;
						best = new BlockPos3i(pos.getX(), y, pos.getZ());
					}
				}
			}
		}
		return Optional.ofNullable(best);
	}

	public static boolean isBlockingOwnerBuildAim(CompanionEntity entity, ServerLevel level, ServerPlayer owner) {
		if (owner == null || owner.isSpectator() || entity.distanceToSqr(owner) > 36.0) {
			return false;
		}
		BlockPos placeCell = resolveOwnerPlacementCell(level, owner);
		if (placeCell != null && entity.getBoundingBox().intersects(new AABB(placeCell))) {
			return true;
		}
		// Also yield if standing directly inside owner's narrow forward aim cone while drawing a bow/crossbow or actively swinging
		boolean aimingRanged = owner.isUsingItem()
				&& (owner.getUseItem().getItem() instanceof BowItem || owner.getUseItem().getItem() instanceof CrossbowItem);
		boolean activeSwing = owner.isSwinging() && Math.abs(entity.getY() - owner.getY()) <= 1.5;
		return (aimingRanged || activeSwing)
				&& PersonalSpaceSolver.isInOwnerAimCone(
						owner.getX(), owner.getZ(), owner.getYRot(),
						entity.getX(), entity.getZ(), 3.8);
	}

	public static Optional<BlockPos3i> findSafeSidestepPos(CompanionEntity entity, ServerLevel level, ServerPlayer owner) {
		BlockPos blockedCell = owner != null ? resolveOwnerPlacementCell(level, owner) : null;
		int bx = entity.getBlockX(), by = entity.getBlockY(), bz = entity.getBlockZ();
		BlockPos.MutableBlockPos feet = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos head = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
		BlockPos3i best = null;
		double bestScore = Double.POSITIVE_INFINITY;

		for (int[] off : SIDESTEP_OFFSETS) {
			int nx = bx + off[0], nz = bz + off[1];
			if (blockedCell != null && blockedCell.getX() == nx && blockedCell.getZ() == nz) {
				continue;
			}
			for (int dy = 0; dy >= -1; dy--) {
				int ny = by + dy;
				feet.set(nx, ny, nz);
				head.set(nx, ny + 1, nz);
				below.set(nx, ny - 1, nz);
				if (!level.isLoaded(feet)) {
					continue;
				}
				if (level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
						&& level.getBlockState(head).getCollisionShape(level, head).isEmpty()
						&& !level.getBlockState(below).getCollisionShape(level, below).isEmpty()
						&& level.getFluidState(feet).isEmpty()
						&& level.getFluidState(below).isEmpty()) {
					double score = off[0] * off[0] + off[1] * off[1];
					if (score < bestScore) {
						bestScore = score;
						best = new BlockPos3i(nx, ny, nz);
					}
					break;
				}
			}
		}
		return Optional.ofNullable(best);
	}

	public static boolean isEnclosedInPitOrBox(CompanionEntity entity, ServerLevel level) {
		if (!entity.onGround() || entity.isInWater()) {
			return false;
		}
		int bx = entity.getBlockX(), by = entity.getBlockY(), bz = entity.getBlockZ();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		boolean headClearAbove = level.getBlockState(pos.set(bx, by + 2, bz)).getCollisionShape(level, pos).isEmpty();
		for (int i = 0; i < 4; i++) {
			int nx = bx + CARDINAL_DX[i], nz = bz + CARDINAL_DZ[i];
			boolean flatFeet = level.getBlockState(pos.set(nx, by, nz)).getCollisionShape(level, pos).isEmpty();
			boolean flatHead = level.getBlockState(pos.set(nx, by + 1, nz)).getCollisionShape(level, pos).isEmpty();
			if (flatFeet && flatHead) {
				return false;
			}
			if (headClearAbove
					&& level.getBlockState(pos.set(nx, by + 1, nz)).getCollisionShape(level, pos).isEmpty()
					&& level.getBlockState(pos.set(nx, by + 2, nz)).getCollisionShape(level, pos).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private static BlockPos resolveOwnerPlacementCell(ServerLevel level, ServerPlayer owner) {
		boolean holdingBlock = owner.getMainHandItem().getItem() instanceof BlockItem
				|| owner.getOffhandItem().getItem() instanceof BlockItem;
		if (!holdingBlock) {
			return null;
		}
		Vec3 eye = owner.getEyePosition();
		Vec3 end = eye.add(owner.getLookAngle().scale(5.0));
		BlockHitResult hit = level.clip(new ClipContext(
				eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, owner));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return null;
		}
		return hit.getBlockPos().relative(hit.getDirection());
	}
}
