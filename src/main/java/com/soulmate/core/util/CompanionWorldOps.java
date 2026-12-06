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
import net.minecraft.util.Mth;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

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

	private static final int SELF_THROWN_IGNORE_TICKS = 200;

	public static int pickupNearbyItems(CompanionEntity entity, ServerLevel level, double radius) {
		return pickupNearbyItems(entity, level, radius, false);
	}

	public static int pickupNearbyItems(
			CompanionEntity entity, ServerLevel level, double radius, boolean respectPickupDelay) {
		double yInflate = Math.min(2.0, Math.max(1.2, radius));
		AABB box = entity.getBoundingBox().inflate(radius, yInflate, radius);
		List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, box, ItemEntity::isAlive);
		int pickedCount = 0;
		for (int i = 0; i < drops.size(); i++) {
			ItemEntity itemEntity = drops.get(i);
			if (respectPickupDelay && itemEntity.hasPickUpDelay()) {
				continue;
			}
			// Never re-pick items the companion just tossed to the player
			if (itemEntity.getOwner() == entity && itemEntity.getAge() < SELF_THROWN_IGNORE_TICKS) {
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

	/**
	 * Physically tosses an item stack in a visible arc from the companion toward the owner.
	 */
	public static void tossStackTowardOwner(CompanionEntity companion, ServerPlayer owner, ItemStack stack) {
		if (stack == null || stack.isEmpty() || !(companion.level() instanceof ServerLevel level)) {
			return;
		}
		double startX = companion.getX();
		double startY = companion.getEyeY() - 0.30;
		double startZ = companion.getZ();
		double dx = owner.getX() - startX;
		double dz = owner.getZ() - startZ;
		double dy = (owner.getY() + 0.85) - startY;
		double horiz = Math.hypot(dx, dz);

		double vx;
		double vz;
		if (horiz > 0.15) {
			double speed = Mth.clamp(horiz * 0.11, 0.11, 0.34);
			vx = (dx / horiz) * speed;
			vz = (dz / horiz) * speed;
		} else {
			vx = 0.0;
			vz = 0.0;
		}
		double vy = Mth.clamp(0.14 + Math.max(0.0, dy) * 0.10 + horiz * 0.012, 0.12, 0.40);

		ItemEntity drop = new ItemEntity(level, startX, startY, startZ, stack.copy());
		drop.setDeltaMovement(vx, vy, vz);
		drop.setThrower(companion);
		drop.setPickUpDelay(6);
		level.addFreshEntity(drop);

		companion.setSmoothLookTarget(owner.getX(), owner.getEyeY(), owner.getZ(), 20L);
		companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
	}

	/**
	 * Finds the nearest collectible dropped item on/above walkable ground (ignoring companion-thrown items and excluded spots).
	 * Airborne drops (e.g., freshly felled tree logs) are projected down to the standing floor beneath them so the companion
	 * walks underneath to catch them naturally.
	 */
	public static Optional<BlockPos3i> findNearestCollectibleDrop(
			CompanionEntity entity,
			ServerLevel level,
			double radius,
			String optionalItemSpec,
			Set<BlockPos3i> excluded) {
		AABB box = entity.getBoundingBox().inflate(radius, 8.0, radius);
		boolean hasFilter = optionalItemSpec != null && !optionalItemSpec.isBlank();
		List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, box, item -> {
			if (!item.isAlive() || item.getItem().isEmpty()) {
				return false;
			}
			if (item.getOwner() == entity && item.getAge() < SELF_THROWN_IGNORE_TICKS) {
				return false;
			}
			return !hasFilter || InventoryComponent.matchesItemSpec(item.getItem(), optionalItemSpec);
		});
		if (drops.isEmpty()) {
			return Optional.empty();
		}
		drops.sort(Comparator.comparingDouble(entity::distanceToSqr));
		int limit = Math.min(drops.size(), 10);
		for (int i = 0; i < limit; i++) {
			ItemEntity drop = drops.get(i);
			BlockPos3i target = projectDropToFloor(level, drop);
			if (excluded != null && excluded.contains(target)) {
				continue;
			}
			return Optional.of(target);
		}
		return Optional.empty();
	}

	private static BlockPos3i projectDropToFloor(ServerLevel level, ItemEntity drop) {
		int bx = drop.getBlockX();
		int by = drop.getBlockY();
		int bz = drop.getBlockZ();
		if (drop.onGround()) {
			return new BlockPos3i(bx, by, bz);
		}
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(bx, by, bz);
		int minY = Math.max(level.getMinY() + 1, by - 10);
		while (cursor.getY() > minY) {
			if (!level.getBlockState(cursor.below()).getCollisionShape(level, cursor.below()).isEmpty()) {
				return new BlockPos3i(bx, cursor.getY(), bz);
			}
			cursor.setY(cursor.getY() - 1);
		}
		return new BlockPos3i(bx, by, bz);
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
		return entity.navigationService().isReachable(
				level, targetPos.getX(), targetPos.getY(), targetPos.getZ(), Math.sqrt(maxEndDistSq), false);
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
	 * Single-source-of-truth eye raycast used by both A* goal checks and BT breaking nodes,
	 * preventing any disagreement between "arrived" and "can break".
	 */
	public static boolean hasLineOfSightToBlock(
			CompanionEntity entity, ServerLevel level, BlockPos targetPos, boolean allowThroughLeaves) {
		return hasLineOfSightFromEye(entity, level, entity.getEyePosition(), targetPos, allowThroughLeaves);
	}

	public static boolean hasLineOfSightFromEye(
			CompanionEntity entity, ServerLevel level, Vec3 eyePos, BlockPos targetPos, boolean allowThroughLeaves) {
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
		for (int step = 0; step < 6; step++) {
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
				if (len < 0.20) {
					return false;
				}
				currentFrom = hit.getLocation().add(dir.scale(0.15 / len));
				continue;
			}
			return false;
		}
		return false;
	}

	/**
	 * Locates a safe, exposed natural earth block nearby (dirt/grass/coarse dirt with open air above and no fluid/player on top)
	 * that the companion can temporarily borrow as scaffolding without damaging player structures.
	 */
	public static Optional<BlockPos3i> findSafeScaffoldSourceBlock(
			CompanionEntity entity, ServerLevel level, int radius) {
		int r = Math.max(2, Math.min(8, radius));
		int bx = entity.getBlockX();
		int by = entity.getBlockY();
		int bz = entity.getBlockZ();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
		BlockPos3i best = null;
		double bestDistSq = Double.POSITIVE_INFINITY;

		for (int dy = 1; dy >= -2; dy--) {
			int y = by + dy;
			if (y <= level.getMinY() + 1 || y >= level.getMaxY() - 2) {
				continue;
			}
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					int x = bx + dx;
					int z = bz + dz;
					// Never dig out the exact block supporting the companion's own feet
					if (dx == 0 && dz == 0 && dy == -1) {
						continue;
					}
					pos.set(x, y, z);
					if (!level.isLoaded(pos)) {
						continue;
					}
					BlockState state = level.getBlockState(pos);
					if (!isSafeNaturalEarth(state)) {
						continue;
					}
					// Must have open non-fluid space above so we never undermine walls, doors, fences, chests, or trunks
					check.set(x, y + 1, z);
					BlockState above = level.getBlockState(check);
					if (!above.getCollisionShape(level, check).isEmpty() || !above.getFluidState().isEmpty()) {
						continue;
					}
					if (hasAdjacentFluid(level, pos, check) || isPlayerStandingAbove(level, pos)) {
						continue;
					}
					double dSq = entity.distanceToSqr(x + 0.5, y + 0.5, z + 0.5);
					if (dSq < bestDistSq) {
						bestDistSq = dSq;
						best = new BlockPos3i(x, y, z);
					}
				}
			}
		}
		return Optional.ofNullable(best);
	}

	private static boolean isSafeNaturalEarth(BlockState state) {
		return state.is(Blocks.DIRT)
				|| state.is(Blocks.GRASS_BLOCK)
				|| state.is(Blocks.COARSE_DIRT)
				|| state.is(Blocks.ROOTED_DIRT)
				|| state.is(Blocks.PODZOL);
	}

	private static boolean hasAdjacentFluid(ServerLevel level, BlockPos pos, BlockPos.MutableBlockPos check) {
		for (Direction dir : Direction.values()) {
			check.setWithOffset(pos, dir);
			if (!level.getFluidState(check).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private static boolean isPlayerStandingAbove(ServerLevel level, BlockPos pos) {
		AABB aboveBox = new AABB(pos).expandTowards(0.0, 1.5, 0.0);
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.getBoundingBox().intersects(aboveBox)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Collects all connected same-species log blocks belonging to one natural tree (bounded BFS, ordered bottom-to-top),
	 * enabling {@code ChopWoodTask} to finish tall trunks cleanly without abandoning floating treetops.
	 */
	public static List<BlockPos3i> collectConnectedTreeLogs(ServerLevel level, BlockPos3i origin, int maxLogs) {
		if (origin == null || maxLogs <= 0) {
			return List.of();
		}
		BlockPos3i base = BudgetedBlockScanner.resolveLowestExposedTrunkLog(level, origin);
		BlockPos basePos = new BlockPos(base.x(), base.y(), base.z());
		BlockState baseState = level.getBlockState(basePos);
		if (!baseState.is(BlockTags.LOGS)) {
			return List.of();
		}
		Block species = baseState.getBlock();
		int limit = Math.max(1, Math.min(64, maxLogs));

		List<BlockPos3i> collected = new ArrayList<>(Math.min(16, limit));
		Set<BlockPos3i> visited = new HashSet<>(32);
		ArrayDeque<BlockPos3i> queue = new ArrayDeque<>(32);
		BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();

		visited.add(base);
		queue.add(base);

		while (!queue.isEmpty() && collected.size() < limit) {
			BlockPos3i cur = queue.poll();
			collected.add(cur);
			for (int dy = -1; dy <= 1; dy++) {
				int ny = cur.y() + dy;
				if (ny < base.y() - 1 || ny > base.y() + 18 || ny < level.getMinY() || ny >= level.getMaxY()) {
					continue;
				}
				for (int dx = -1; dx <= 1; dx++) {
					int nx = cur.x() + dx;
					if (Math.abs(nx - base.x()) > 4) {
						continue;
					}
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dy == 0 && dz == 0) {
							continue;
						}
						int nz = cur.z() + dz;
						if (Math.abs(nz - base.z()) > 4) {
							continue;
						}
						BlockPos3i next = new BlockPos3i(nx, ny, nz);
						if (visited.contains(next)) {
							continue;
						}
						check.set(nx, ny, nz);
						if (!level.isLoaded(check) || !level.getBlockState(check).is(species)) {
							continue;
						}
						visited.add(next);
						queue.add(next);
					}
				}
			}
		}

		collected.sort(Comparator.comparingInt(BlockPos3i::y)
				.thenComparingInt(p -> Math.abs(p.x() - base.x()) + Math.abs(p.z() - base.z())));
		return List.copyOf(collected);
	}
}
