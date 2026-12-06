package com.soulmate.core.util;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.world.WorldInteractionService;
import com.soulmate.core.world.WorldPerceptionService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Thin compatibility facade delegating to {@link WorldInteractionService} and {@link WorldPerceptionService}.
 */
public final class CompanionWorldOps {
	private CompanionWorldOps() {
	}

	public static boolean breakBlockWithDrops(CompanionEntity entity, ServerLevel level, BlockPos pos) {
		return WorldInteractionService.breakBlockWithDrops(entity, level, pos);
	}

	public static int pickupNearbyItems(CompanionEntity entity, ServerLevel level, double radius) {
		return WorldInteractionService.pickupNearbyItems(entity, level, radius);
	}

	public static int pickupNearbyItems(
			CompanionEntity entity, ServerLevel level, double radius, boolean respectPickupDelay) {
		return WorldInteractionService.pickupNearbyItems(entity, level, radius, respectPickupDelay);
	}

	public static void tossStackTowardOwner(CompanionEntity companion, ServerPlayer owner, ItemStack stack) {
		WorldInteractionService.tossStackTowardOwner(companion, owner, stack);
	}

	public static Optional<BlockPos3i> findNearestCollectibleDrop(
			CompanionEntity entity, ServerLevel level, double radius, String optionalItemSpec, Set<BlockPos3i> excluded) {
		return WorldPerceptionService.findNearestCollectibleDrop(entity, level, radius, optionalItemSpec, excluded);
	}

	public static Optional<FoodTarget> findSafeFoodTarget(CompanionEntity entity, ServerLevel level, double radius) {
		return WorldPerceptionService.findSafeFoodTarget(entity, level, radius);
	}

	public static boolean isPathReachable(CompanionEntity entity, ServerLevel level, BlockPos targetPos, double maxEndDistSq) {
		return WorldPerceptionService.isPathReachable(entity, level, targetPos, maxEndDistSq);
	}

	public static boolean isSafeWildFoodAnimal(ServerLevel level, Animal animal) {
		return WorldPerceptionService.isSafeWildFoodAnimal(level, animal);
	}

	public static boolean harvestRipeCropAndReplant(CompanionEntity entity, ServerLevel level, BlockPos pos) {
		return WorldInteractionService.harvestRipeCropAndReplant(entity, level, pos);
	}

	public static boolean huntWildFoodTarget(CompanionEntity entity, ServerLevel level, int entityId) {
		return WorldInteractionService.huntWildFoodTarget(entity, level, entityId);
	}

	public static boolean assistOwnerAgainstHostiles(
			CompanionEntity entity, ServerLevel level, ServerPlayer owner, double radius) {
		return WorldInteractionService.assistOwnerAgainstHostiles(entity, level, owner, radius);
	}

	public static Vec3 resolveWalkableTarget(ServerLevel level, CompanionEntity entity, double x, double y, double z) {
		return WorldPerceptionService.resolveWalkableTarget(level, entity, x, y, z);
	}

	public static boolean isBlockExposed(ServerLevel level, BlockPos pos) {
		return WorldPerceptionService.isBlockExposed(level, pos);
	}

	public static boolean hasLineOfSightToBlock(
			CompanionEntity entity, ServerLevel level, BlockPos targetPos, boolean allowThroughLeaves) {
		return WorldPerceptionService.hasLineOfSightToBlock(entity, level, targetPos, allowThroughLeaves);
	}

	public static boolean hasLineOfSightFromEye(
			CompanionEntity entity, ServerLevel level, Vec3 eyePos, BlockPos targetPos, boolean allowThroughLeaves) {
		return WorldPerceptionService.hasLineOfSightFromEye(entity, level, eyePos, targetPos, allowThroughLeaves);
	}

	public static Optional<BlockPos3i> findSafeScaffoldSourceBlock(CompanionEntity entity, ServerLevel level, int radius) {
		return WorldPerceptionService.findSafeScaffoldSourceBlock(entity, level, radius);
	}

	public static List<BlockPos3i> collectConnectedTreeLogs(ServerLevel level, BlockPos3i origin, int maxLogs) {
		return WorldPerceptionService.collectConnectedTreeLogs(level, origin, maxLogs);
	}
}
