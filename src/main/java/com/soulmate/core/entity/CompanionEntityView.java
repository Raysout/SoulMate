package com.soulmate.core.entity;

import com.soulmate.api.CompanionView;
import com.soulmate.core.state.WorldCompanionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * Adapter exposing {@link CompanionEntity} through the pure {@link CompanionView} API contract.
 */
final class CompanionEntityView implements CompanionView {
	private final CompanionEntity entity;

	CompanionEntityView(CompanionEntity entity) {
		this.entity = entity;
	}

	@Override
	public UUID companionUuid() {
		return entity.getUUID();
	}

	@Override
	public UUID ownerUuid() {
		return entity.ownerUuid();
	}

	@Override
	public int generationId() {
		return entity.generationId();
	}

	@Override
	public double x() {
		return entity.getX();
	}

	@Override
	public double y() {
		return entity.getY();
	}

	@Override
	public double z() {
		return entity.getZ();
	}

	@Override
	public boolean isOwnerOnline() {
		return resolveOwner() != null;
	}

	@Override
	public boolean isOwnerInSameDimension() {
		ServerPlayer owner = resolveOwner();
		return owner != null && owner.level() == entity.level();
	}

	@Override
	public double ownerX() {
		ServerPlayer owner = resolveOwner();
		return owner != null ? owner.getX() : entity.getX();
	}

	@Override
	public double ownerY() {
		ServerPlayer owner = resolveOwner();
		return owner != null ? owner.getY() : entity.getY();
	}

	@Override
	public double ownerZ() {
		ServerPlayer owner = resolveOwner();
		return owner != null ? owner.getZ() : entity.getZ();
	}

	@Override
	public double ownerEyeY() {
		ServerPlayer owner = resolveOwner();
		return owner != null ? owner.getEyeY() : entity.getEyeY();
	}

	@Override
	public double distanceToOwnerSq() {
		ServerPlayer owner = resolveOwner();
		if (owner == null || owner.level() != entity.level()) {
			return Double.POSITIVE_INFINITY;
		}
		return entity.distanceToSqr(owner);
	}

	@Override
	public void navigateTo(double x, double y, double z, double speedModifier) {
		entity.clearLookTarget();
		entity.getNavigation().moveTo(x, y, z, speedModifier);
	}

	@Override
	public boolean navigateToOwner(double speedModifier) {
		ServerPlayer owner = resolveOwner();
		if (owner == null || owner.level() != entity.level()) {
			return false;
		}
		entity.clearLookTarget();
		if (owner.onGround() || owner.isInWater()) {
			return entity.getNavigation().moveTo(owner, speedModifier);
		}
		// When the owner is airborne (jumping or flying), project down to the nearest solid ground block
		// so GroundPathNavigation doesn't fail trying to path to a midair block.
		ServerLevel level = (ServerLevel) entity.level();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(
				owner.getBlockX(), owner.getBlockY(), owner.getBlockZ());
		int minY = Math.max(level.getMinY(), cursor.getY() - 24);
		while (cursor.getY() > minY) {
			if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
				return entity.getNavigation().moveTo(
						owner.getX(), cursor.getY() + 1.0, owner.getZ(), speedModifier);
			}
			cursor.setY(cursor.getY() - 1);
		}
		return entity.getNavigation().moveTo(owner, speedModifier);
	}

	@Override
	public void stopNavigation() {
		entity.getNavigation().stop();
	}

	@Override
	public boolean isNavigating() {
		return entity.getNavigation().isInProgress();
	}

	@Override
	public void lookAt(double x, double y, double z) {
		entity.setSmoothLookTarget(x, y, z, 12L);
	}

	@Override
	public boolean teleportNearOwner() {
		ServerPlayer owner = resolveOwner();
		if (owner == null || !(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		WorldCompanionManager.get(level.getServer()).recallCompanion(owner);
		return true;
	}

	private ServerPlayer resolveOwner() {
		UUID ownerId = entity.ownerUuid();
		if (ownerId == null || !(entity.level() instanceof ServerLevel serverLevel)) {
			return null;
		}
		return serverLevel.getServer().getPlayerList().getPlayer(ownerId);
	}
}
