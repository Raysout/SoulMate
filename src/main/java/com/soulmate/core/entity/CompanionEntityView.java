package com.soulmate.core.entity;

import com.soulmate.api.CompanionView;
import com.soulmate.core.state.WorldCompanionManager;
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
		entity.getNavigation().moveTo(x, y, z, speedModifier);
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
		entity.getLookControl().setLookAt(x, y, z);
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
