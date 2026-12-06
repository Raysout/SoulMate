package com.soulmate.core.util;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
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
		return pickupNearbyItems(entity, level, radius, false);
	}

	public static int pickupNearbyItems(
			CompanionEntity entity, ServerLevel level, double radius, boolean respectPickupDelay) {
		AABB box = entity.getBoundingBox().inflate(radius, 3.0, radius);
		List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, box, ItemEntity::isAlive);
		int pickedCount = 0;
		for (int i = 0; i < drops.size(); i++) {
			ItemEntity itemEntity = drops.get(i);
			if (respectPickupDelay && itemEntity.hasPickUpDelay()) {
				continue;
			}
			// Avoid immediately re-picking items the companion just dropped for a full-inventory owner
			if (itemEntity.getOwner() == entity && itemEntity.getAge() < 80) {
				continue;
			}
			ItemStack stack = itemEntity.getItem();
			int before = stack.getCount();
			ItemStack remainder = entity.inventory().addItem(stack);
			int taken = before - remainder.getCount();
			if (taken > 0) {
				pickedCount += taken;
				entity.take(itemEntity, taken);
				level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
						SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.25f,
						((entity.getRandom().nextFloat() - entity.getRandom().nextFloat()) * 0.7f + 1.0f) * 2.0f);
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

		// Priority 1: Dropped edible items on the ground (only reachable)
		List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, box,
				item -> item.isAlive() && InventoryComponent.isEdible(item.getItem()));
		items.sort((a, b) -> Double.compare(entity.distanceToSqr(a), entity.distanceToSqr(b)));
		for (int i = 0; i < Math.min(items.size(), 6); i++) {
			ItemEntity candidate = items.get(i);
			BlockPos pos = candidate.blockPosition();
			if (isPathReachable(entity, level, pos, 9.0)) {
				return Optional.of(new FoodTarget(
						FoodTarget.Kind.DROPPED_ITEM,
						new BlockPos3i(pos.getX(), pos.getY(), pos.getZ()),
						candidate.getId()));
			}
		}

		// Priority 2: Ripe crops within modest radius (replanted after harvest, only reachable)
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
						BlockPos foundPos = cursor.immutable();
						if (isPathReachable(entity, level, foundPos, 9.0)) {
							return Optional.of(new FoodTarget(
									FoodTarget.Kind.RIPE_CROP,
									new BlockPos3i(foundPos.getX(), foundPos.getY(), foundPos.getZ()),
									-1));
						}
					}
				}
			}
		}

		// Priority 3: Wild passive food animals (NEVER named, leashed, tamed, fenced, or unreachable across cave roofs!)
		List<Animal> animals = level.getEntitiesOfClass(Animal.class, box,
				animal -> isSafeWildFoodAnimal(level, animal));
		animals.sort((a, b) -> Double.compare(entity.distanceToSqr(a), entity.distanceToSqr(b)));
		for (int i = 0; i < Math.min(animals.size(), 6); i++) {
			Animal candidate = animals.get(i);
			BlockPos pos = candidate.blockPosition();
			if (isPathReachable(entity, level, pos, 9.0)) {
				return Optional.of(new FoodTarget(
						FoodTarget.Kind.WILD_ANIMAL,
						new BlockPos3i(pos.getX(), pos.getY(), pos.getZ()),
						candidate.getId()));
			}
		}
		return Optional.empty();
	}

	public static boolean isPathReachable(CompanionEntity entity, ServerLevel level, BlockPos targetPos, double maxEndDistSq) {
		if (entity.blockPosition().distSqr(targetPos) <= maxEndDistSq
				&& hasLineOfSightToBlock(entity, level, targetPos, true)) {
			return true;
		}
		Path path = entity.getNavigation().createPath(targetPos, 1);
		if (path == null) {
			return false;
		}
		if (path.canReach()) {
			return true;
		}
		Node end = path.getEndNode();
		if (end == null) {
			return false;
		}
		double dx = (end.x + 0.5) - (targetPos.getX() + 0.5);
		double dy = (end.y + 0.5) - (targetPos.getY() + 0.5);
		double dz = (end.z + 0.5) - (targetPos.getZ() + 0.5);
		return dx * dx + dy * dy + dz * dz <= maxEndDistSq;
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

	/**
	 * Returns true only if at least one of the 6 adjacent faces is open (no collision),
	 * preventing the scanner from x-ray targeting buried dirt/stone underneath grass or walls.
	 */
	public static boolean isBlockExposed(ServerLevel level, BlockPos pos) {
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		for (Direction dir : Direction.values()) {
			neighbor.setWithOffset(pos, dir);
			if (level.getBlockState(neighbor).getCollisionShape(level, neighbor).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Raycasts from the companion's eyes to the target block's center and exposed faces so the companion
	 * never breaks blocks through grass, walls, or other solid obstructions.
	 */
	public static boolean hasLineOfSightToBlock(
			CompanionEntity entity, ServerLevel level, BlockPos targetPos, boolean allowThroughLeaves) {
		Vec3 eyePos = entity.getEyePosition();
		if (rayHitsTarget(entity, level, eyePos, Vec3.atCenterOf(targetPos), targetPos, allowThroughLeaves)) {
			return true;
		}
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		for (Direction dir : Direction.values()) {
			neighbor.setWithOffset(targetPos, dir);
			BlockState nState = level.getBlockState(neighbor);
			boolean passable = nState.getCollisionShape(level, neighbor).isEmpty()
					|| (allowThroughLeaves && nState.is(BlockTags.LEAVES));
			if (!passable) {
				continue;
			}
			Vec3 facePoint = new Vec3(
					targetPos.getX() + 0.5 + dir.getStepX() * 0.48,
					targetPos.getY() + 0.5 + dir.getStepY() * 0.48,
					targetPos.getZ() + 0.5 + dir.getStepZ() * 0.48);
			if (rayHitsTarget(entity, level, eyePos, facePoint, targetPos, allowThroughLeaves)) {
				return true;
			}
		}
		return false;
	}

	private static boolean rayHitsTarget(
			CompanionEntity entity,
			ServerLevel level,
			Vec3 from,
			Vec3 to,
			BlockPos targetPos,
			boolean allowThroughLeaves) {
		Vec3 currentFrom = from;
		for (int step = 0; step < 3; step++) {
			BlockHitResult hit = level.clip(new ClipContext(
					currentFrom, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
			if (hit.getType() == HitResult.Type.MISS) {
				return true;
			}
			BlockPos hitPos = hit.getBlockPos();
			if (hitPos.equals(targetPos)) {
				return true;
			}
			if (allowThroughLeaves && level.getBlockState(hitPos).is(BlockTags.LEAVES)) {
				Vec3 dir = to.subtract(currentFrom);
				double len = dir.length();
				if (len < 0.25) {
					return false;
				}
				currentFrom = hit.getLocation().add(dir.scale(0.15 / len));
				continue;
			}
			return false;
		}
		return false;
	}
}
