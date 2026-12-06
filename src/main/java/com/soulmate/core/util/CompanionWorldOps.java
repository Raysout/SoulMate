package com.soulmate.core.util;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * Safe world interaction helpers (block harvesting, loot pickup, anti-griefing food discovery).
 * Keeps {@code CompanionEntity} and {@code CompanionEntityView} thin and modular.
 */
public final class CompanionWorldOps {
	private CompanionWorldOps() {
	}

	public static boolean breakBlockWithDrops(CompanionEntity entity, ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return false;
		}
		ItemStack tool = entity.getMainHandItem();
		Block.dropResources(state, level, pos, level.getBlockEntity(pos), entity, tool);
		boolean removed = level.removeBlock(pos, false);
		level.levelEvent(2001, pos, Block.getId(state));
		if (removed && tool.isDamageableItem()) {
			tool.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
		}
		return removed;
	}

	public static int pickupNearbyItems(CompanionEntity entity, ServerLevel level, double radius) {
		AABB box = entity.getBoundingBox().inflate(radius, 2.0, radius);
		List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, box, ItemEntity::isAlive);
		int pickedCount = 0;
		for (int i = 0; i < drops.size(); i++) {
			ItemEntity itemEntity = drops.get(i);
			ItemStack stack = itemEntity.getItem();
			int before = stack.getCount();
			ItemStack remainder = entity.inventory().addItem(stack);
			int taken = before - remainder.getCount();
			if (taken > 0) {
				pickedCount += taken;
				if (remainder.isEmpty()) {
					itemEntity.discard();
				} else {
					itemEntity.setItem(remainder);
				}
			}
		}
		return pickedCount;
	}

	public static Optional<FoodTarget> findSafeFoodTarget(CompanionEntity entity, ServerLevel level, double radius) {
		AABB box = entity.getBoundingBox().inflate(radius, 6.0, radius);

		// Priority 1: Dropped edible items on the ground
		List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, box,
				item -> item.isAlive() && InventoryComponent.isEdible(item.getItem()));
		if (!items.isEmpty()) {
			ItemEntity closest = items.get(0);
			double bestDist = entity.distanceToSqr(closest);
			for (int i = 1; i < items.size(); i++) {
				double d = entity.distanceToSqr(items.get(i));
				if (d < bestDist) {
					bestDist = d;
					closest = items.get(i);
				}
			}
			return Optional.of(new FoodTarget(
					FoodTarget.Kind.DROPPED_ITEM,
					new BlockPos3i(closest.getBlockX(), closest.getBlockY(), closest.getBlockZ()),
					closest.getId()));
		}

		// Priority 2: Ripe crops within modest radius (replanted after harvest)
		int r = (int) Math.min(10, Math.max(4, radius));
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int cx = entity.getBlockX(), cy = entity.getBlockY(), cz = entity.getBlockZ();
		int checks = 0;
		for (int dy = -2; dy <= 2 && checks < 256; dy++) {
			for (int dx = -r; dx <= r && checks < 256; dx++) {
				for (int dz = -r; dz <= r && checks < 256; dz++) {
					checks++;
					cursor.set(cx + dx, cy + dy, cz + dz);
					BlockState st = level.getBlockState(cursor);
					if (st.getBlock() instanceof CropBlock crop && crop.isMaxAge(st)) {
						return Optional.of(new FoodTarget(
								FoodTarget.Kind.RIPE_CROP,
								new BlockPos3i(cursor.getX(), cursor.getY(), cursor.getZ()),
								-1));
					}
				}
			}
		}

		// Priority 3: Wild passive food animals (NEVER named, leashed, tamed, or fenced!)
		List<Animal> animals = level.getEntitiesOfClass(Animal.class, box,
				animal -> isSafeWildFoodAnimal(level, animal));
		if (!animals.isEmpty()) {
			Animal closest = animals.get(0);
			return Optional.of(new FoodTarget(
					FoodTarget.Kind.WILD_ANIMAL,
					new BlockPos3i(closest.getBlockX(), closest.getBlockY(), closest.getBlockZ()),
					closest.getId()));
		}
		return Optional.empty();
	}

	public static boolean isSafeWildFoodAnimal(ServerLevel level, Animal animal) {
		if (!animal.isAlive() || animal.isBaby() || animal.hasCustomName()) {
			return false;
		}
		if (animal instanceof TamableAnimal tamable && tamable.isTame()) {
			return false;
		}
		if (animal instanceof Leashable leashable && leashable.isLeashed()) {
			return false;
		}
		boolean edibleMob = animal instanceof Pig || animal instanceof Cow
				|| animal instanceof Sheep || animal instanceof Chicken || animal instanceof Rabbit;
		if (!edibleMob) {
			return false;
		}
		BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
		int ax = animal.getBlockX(), ay = animal.getBlockY(), az = animal.getBlockZ();
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				check.set(ax + dx, ay, az + dz);
				BlockState st = level.getBlockState(check);
				if (st.is(BlockTags.FENCES) || st.is(BlockTags.FENCE_GATES)) {
					return false;
				}
			}
		}
		return true;
	}

	public static boolean harvestRipeCropAndReplant(CompanionEntity entity, ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) {
			return false;
		}
		Block.dropResources(state, level, pos, null, entity, ItemStack.EMPTY);
		level.setBlock(pos, crop.getStateForAge(0), Block.UPDATE_ALL);
		entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		return true;
	}

	public static boolean huntWildFoodTarget(CompanionEntity entity, ServerLevel level, int entityId) {
		Entity target = level.getEntity(entityId);
		if (!(target instanceof Animal animal) || !isSafeWildFoodAnimal(level, animal)) {
			return false;
		}
		if (entity.distanceToSqr(animal) > 9.0) {
			return false;
		}
		entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		animal.hurtServer(level, level.damageSources().mobAttack(entity), 5.0f);
		return true;
	}

	public static boolean assistOwnerAgainstHostiles(
			CompanionEntity entity, ServerLevel level, ServerPlayer owner, double radius) {
		AABB box = owner.getBoundingBox().inflate(radius, 4.0, radius);
		List<Mob> threats = level.getEntitiesOfClass(Mob.class, box,
				mob -> mob.isAlive() && mob != entity && (mob instanceof Enemy || mob.getTarget() == owner));
		if (threats.isEmpty()) {
			return false;
		}
		Mob closest = threats.get(0);
		double bestDist = owner.distanceToSqr(closest);
		for (int i = 1; i < threats.size(); i++) {
			double d = owner.distanceToSqr(threats.get(i));
			if (d < bestDist) {
				bestDist = d;
				closest = threats.get(i);
			}
		}
		if (entity.distanceToSqr(closest) <= 10.24) {
			entity.getNavigation().stop();
			entity.setSmoothLookTarget(closest.getX(), closest.getEyeY(), closest.getZ(), 8L);
			entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			closest.hurtServer(level, level.damageSources().mobAttack(entity), 4.0f);
		} else {
			entity.clearLookTarget();
			entity.getNavigation().moveTo(closest, 1.30);
		}
		return true;
	}

	/**
	 * Projects an elevated or solid block target (e.g. upper tree log) onto a walkable ground position
	 * directly beneath or adjacent to the block so {@code GroundPathNavigation} never stalls trying to
	 * pathfind to floating air coordinates.
	 */
	public static Vec3 resolveWalkableTarget(ServerLevel level, CompanionEntity entity, double x, double y, double z) {
		int bx = (int) Math.floor(x);
		int by = (int) Math.floor(y);
		int bz = (int) Math.floor(z);
		if (Math.abs(y - entity.getY()) <= 1.5 && isStandable(level, bx, by, bz)) {
			return new Vec3(x, y, z);
		}

		// 1. Prefer standing directly underneath an elevated target (e.g. chopped lower trunk)
		int searchTop = Math.min(by - 1, entity.getBlockY() + 2);
		int searchBottom = Math.max(level.getMinY() + 1, entity.getBlockY() - 6);
		for (int sy = searchTop; sy >= searchBottom; sy--) {
			if (isStandable(level, bx, sy, bz)) {
				return new Vec3(bx + 0.5, sy, bz + 0.5);
			}
		}

		// 2. Otherwise pick the closest standable adjacent cell around the trunk/column
		int[] dxs = {1, -1, 0, 0};
		int[] dzs = {0, 0, 1, -1};
		Vec3 best = null;
		double bestDistSq = Double.POSITIVE_INFINITY;
		for (int i = 0; i < 4; i++) {
			int nx = bx + dxs[i];
			int nz = bz + dzs[i];
			for (int sy = entity.getBlockY() + 2; sy >= searchBottom; sy--) {
				if (isStandable(level, nx, sy, nz)) {
					double cx = nx + 0.5;
					double cz = nz + 0.5;
					double dx = cx - entity.getX();
					double dz = cz - entity.getZ();
					double dSq = dx * dx + dz * dz;
					if (dSq < bestDistSq) {
						bestDistSq = dSq;
						best = new Vec3(cx, sy, cz);
					}
					break;
				}
			}
		}
		return best != null ? best : new Vec3(x, entity.getY(), z);
	}

	private static boolean isStandable(ServerLevel level, int x, int y, int z) {
		BlockPos feet = new BlockPos(x, y, z);
		BlockPos head = feet.above();
		BlockPos below = feet.below();
		return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
				&& level.getBlockState(head).getCollisionShape(level, head).isEmpty()
				&& !level.getBlockState(below).getCollisionShape(level, below).isEmpty();
	}
}
