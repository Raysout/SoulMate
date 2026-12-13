package com.soulmate.core.world;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.util.BudgetedBlockScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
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
 * Read-only world perception queries for {@code CompanionBrain}:
 * line-of-sight raycasts, drop/food/scaffold discovery, tree-trunk BFS, and exposure checks.
 */
public final class WorldPerceptionService {
	private WorldPerceptionService() {
	}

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
			if (item.getOwner() == entity && item.getAge() < WorldInteractionService.SELF_THROWN_IGNORE_TICKS) {
				return false;
			}
			// Skip drops resting motionless high overhead (e.g., stuck on top of tree leaves)
			// so the companion never stands staring beneath a tree waiting for an item that isn't falling.
			if (item.onGround() && item.getY() > entity.getY() + 2.5) {
				return false;
			}
			return !hasFilter || ItemPolicy.matchesItemSpec(item.getItem(), optionalItemSpec);
		});
		if (drops.isEmpty()) {
			return Optional.empty();
		}
		drops.sort(Comparator.comparingDouble(entity::distanceToSqr));
		int limit = Math.min(drops.size(), 10);
		for (int i = 0; i < limit; i++) {
			BlockPos3i target = projectDropToFloor(level, drops.get(i));
			if (excluded == null || !excluded.contains(target)) {
				return Optional.of(target);
			}
		}
		return Optional.empty();
	}

	private static BlockPos3i projectDropToFloor(ServerLevel level, ItemEntity drop) {
		int bx = drop.getBlockX(), by = drop.getBlockY(), bz = drop.getBlockZ();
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

		List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, box,
				item -> item.isAlive() && ItemPolicy.isEdible(item.getItem()));
		items.sort(Comparator.comparingDouble(entity::distanceToSqr));
		for (int i = 0; i < Math.min(items.size(), 6); i++) {
			ItemEntity candidate = items.get(i);
			BlockPos pos = candidate.blockPosition();
			if (isPathReachable(entity, level, pos, 9.0)) {
				return Optional.of(new FoodTarget(
						FoodTarget.Kind.DROPPED_ITEM, new BlockPos3i(pos.getX(), pos.getY(), pos.getZ()), candidate.getId()));
			}
		}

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
									FoodTarget.Kind.RIPE_CROP, new BlockPos3i(foundPos.getX(), foundPos.getY(), foundPos.getZ()), -1));
						}
					}
				}
			}
		}

		List<Animal> animals = level.getEntitiesOfClass(Animal.class, box, a -> isSafeWildFoodAnimal(entity, level, a));
		animals.sort(Comparator.comparingDouble(entity::distanceToSqr));
		for (int i = 0; i < Math.min(animals.size(), 12); i++) {
			Animal candidate = animals.get(i);
			BlockPos pos = candidate.blockPosition();
			boolean closeVisible = entity.distanceToSqr(candidate) <= 144.0
					&& hasLineOfSightToBlock(entity, level, pos, true);
			if (closeVisible || isPathReachable(entity, level, pos, 9.0)) {
				return Optional.of(new FoodTarget(
						FoodTarget.Kind.WILD_ANIMAL, new BlockPos3i(pos.getX(), pos.getY(), pos.getZ()), candidate.getId()));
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

	private static final double HOME_LIVESTOCK_SAFE_RADIUS_SQ = 24.0 * 24.0;

	public static boolean isSafeWildFoodAnimal(ServerLevel level, Animal animal) {
		return isSafeWildFoodAnimal(null, level, animal);
	}

	public static boolean isSafeWildFoodAnimal(CompanionEntity companion, ServerLevel level, Animal animal) {
		if (!animal.isAlive() || animal.isBaby() || animal.hasCustomName()) {
			return false;
		}
		if ((animal instanceof TamableAnimal tamable && tamable.isTame())
				|| (animal instanceof Leashable leashable && leashable.isLeashed())) {
			return false;
		}
		if (!(animal instanceof Pig || animal instanceof Cow || animal instanceof Sheep
				|| animal instanceof Chicken || animal instanceof Rabbit)) {
			return false;
		}
		// Never hunt livestock near remembered home base or STAY anchor
		if (companion != null) {
			Optional<BlockPos3i> homeOpt = companion.brain().spatialMemory().homeAnchor();
			if (homeOpt.isPresent()) {
				BlockPos3i home = homeOpt.get();
				double dx = animal.getX() - (home.x() + 0.5);
				double dz = animal.getZ() - (home.z() + 0.5);
				if (dx * dx + dz * dz <= HOME_LIVESTOCK_SAFE_RADIUS_SQ) {
					return false;
				}
			}
			Optional<BlockPos3i> stayOpt = companion.stayAnchor();
			if (stayOpt.isPresent()) {
				BlockPos3i stay = stayOpt.get();
				double dx = animal.getX() - (stay.x() + 0.5);
				double dz = animal.getZ() - (stay.z() + 0.5);
				if (dx * dx + dz * dz <= HOME_LIVESTOCK_SAFE_RADIUS_SQ) {
					return false;
				}
			}
		}
		BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
		int ax = animal.getBlockX(), ay = animal.getBlockY(), az = animal.getBlockZ();
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -4; dx <= 4; dx++) {
				for (int dz = -4; dz <= 4; dz++) {
					check.set(ax + dx, ay + dy, az + dz);
					BlockState st = level.getBlockState(check);
					if (st.is(BlockTags.FENCES) || st.is(BlockTags.FENCE_GATES) || st.is(BlockTags.WALLS)) {
						return false;
					}
				}
			}
		}
		// Bounded BFS catches pens > 9x9 and non-fence walls (cobblestone, glass, dirt pits)
		return !LivestockEnclosureDetector.isEnclosed(level, animal.blockPosition());
	}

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
			CompanionEntity entity, ServerLevel level, Vec3 from, Vec3 to, BlockPos targetPos, boolean allowThroughLeaves) {
		Vec3 currentFrom = from;
		for (int step = 0; step < 6; step++) {
			BlockHitResult hit = level.clip(new ClipContext(
					currentFrom, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
			if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(targetPos)) {
				return true;
			}
			if (allowThroughLeaves && level.getBlockState(hit.getBlockPos()).is(BlockTags.LEAVES)) {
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

	public static Optional<BlockPos3i> findSafeScaffoldSourceBlock(CompanionEntity entity, ServerLevel level, int radius) {
		int r = Math.max(2, Math.min(8, radius));
		int bx = entity.getBlockX(), by = entity.getBlockY(), bz = entity.getBlockZ();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
		BlockPos3i best = null;
		double bestDistSq = Double.POSITIVE_INFINITY;

		int checks = 0;
		for (int ring = 1; ring <= r && checks < 256; ring++) {
			for (int dy = 1; dy >= -2 && checks < 256; dy--) {
				int y = by + dy;
				if (y <= level.getMinY() + 1 || y >= level.getMaxY() - 2) {
					continue;
				}
				for (int dx = -ring; dx <= ring && checks < 256; dx++) {
					for (int dz = -ring; dz <= ring && checks < 256; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
							continue;
						}
						checks++;
						int x = bx + dx, z = bz + dz;
						pos.set(x, y, z);
						if (!level.isLoaded(pos) || !isSafeNaturalEarth(level.getBlockState(pos))) {
							continue;
						}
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
		}
		return Optional.ofNullable(best);
	}

	public static List<BlockPos3i> collectConnectedTreeLogs(ServerLevel level, BlockPos3i origin, int maxLogs) {
		if (origin == null || maxLogs <= 0) {
			return List.of();
		}
		BlockPos3i base = BudgetedBlockScanner.resolveLowestExposedTrunkLog(level, origin);
		BlockState baseState = level.getBlockState(new BlockPos(base.x(), base.y(), base.z()));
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
						check.set(nx, ny, nz);
						if (!visited.contains(next) && level.isLoaded(check) && level.getBlockState(check).is(species)
								&& BudgetedBlockScanner.isNaturalTreeLog(level, check)) {
							visited.add(next);
							queue.add(next);
						}
					}
				}
			}
		}
		collected.sort(Comparator.comparingInt(BlockPos3i::y)
				.thenComparingInt(p -> Math.abs(p.x() - base.x()) + Math.abs(p.z() - base.z())));
		return List.copyOf(collected);
	}

	private static boolean isSafeNaturalEarth(BlockState state) {
		return state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.COARSE_DIRT)
				|| state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.PODZOL);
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
	 * Computes the safe exploration radius clamped by {@code SoulMateConfig} and server {@code simulationDistance}
	 * so the companion never walks into unloaded/unsimulated chunks.
	 */
	public static int effectiveExploreRadius(ServerLevel level) {
		int cfgRadius = SoulMateConfig.current().exploreSearchRadius();
		if (cfgRadius <= 0) {
			return 0;
		}
		int simChunks = Math.max(2, level.getServer().getPlayerList().getSimulationDistance());
		int safeLoadedLimit = Math.max(16, (simChunks - 1) * 16 - 4);
		return Math.min(cfgRadius, safeLoadedLimit);
	}

	public static boolean isUnderOpenSky(ServerLevel level, BlockPos pos) {
		if (level.canSeeSky(pos.above())) {
			return true;
		}
		int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
		return pos.getY() >= surfY - 3;
	}

	private static final int[][] WAYPOINT_JITTER = {{0, 0}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}};

	/**
	 * Resolves a loaded, standable, dry, hazard-free exploration waypoint at {@code (origin.x + offsetX, origin.z + offsetZ)}.
	 */
	public static Optional<BlockPos3i> resolveExploreWaypoint(
			ServerLevel level, BlockPos3i origin, int offsetX, int offsetZ, boolean preferUnderground) {
		int baseX = origin.x() + offsetX;
		int baseZ = origin.z() + offsetZ;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

		if (!preferUnderground) {
			for (int[] jitter : WAYPOINT_JITTER) {
				int x = baseX + jitter[0];
				int z = baseZ + jitter[1];
				if (!level.isLoaded(p.set(x, origin.y(), z))) {
					continue;
				}
				int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				if (isSafeDryExploreCell(level, p, x, surfY, z)) {
					return Optional.of(new BlockPos3i(x, surfY, z));
				}
			}
			return Optional.empty();
		}

		// Underground/cave exploration: scan vertically around origin.y() (+/- 8 blocks) for open cave floor
		if (!level.isLoaded(p.set(baseX, origin.y(), baseZ))) {
			return Optional.empty();
		}
		for (int delta = 0; delta <= 8; delta++) {
			int[] ys = delta == 0 ? new int[]{origin.y()} : new int[]{origin.y() + delta, origin.y() - delta};
			for (int y : ys) {
				if (y <= level.getMinY() + 1 || y >= level.getMaxY() - 2) {
					continue;
				}
				if (isSafeDryExploreCell(level, p, baseX, y, baseZ)) {
					return Optional.of(new BlockPos3i(baseX, y, baseZ));
				}
			}
		}
		return Optional.empty();
	}

	private static boolean isSafeDryExploreCell(
			ServerLevel level, BlockPos.MutableBlockPos p, int x, int y, int z) {
		BlockState feet = level.getBlockState(p.set(x, y, z));
		BlockState head = level.getBlockState(p.set(x, y + 1, z));
		BlockState floor = level.getBlockState(p.set(x, y - 1, z));
		if (!feet.getFluidState().isEmpty() || !head.getFluidState().isEmpty() || !floor.getFluidState().isEmpty()) {
			return false;
		}
		if (!feet.getCollisionShape(level, p.set(x, y, z)).isEmpty()
				|| !head.getCollisionShape(level, p.set(x, y + 1, z)).isEmpty()
				|| floor.getCollisionShape(level, p.set(x, y - 1, z)).isEmpty()) {
			return false;
		}
		return !isExploreHazard(feet) && !isExploreHazard(head) && !isExploreHazard(floor);
	}

	private static boolean isExploreHazard(BlockState state) {
		if (state.getFluidState().is(FluidTags.LAVA)) {
			return true;
		}
		Block b = state.getBlock();
		return b instanceof FireBlock || b instanceof MagmaBlock || b instanceof CactusBlock
				|| b instanceof SweetBerryBushBlock || b instanceof CampfireBlock || b instanceof PowderSnowBlock;
	}
}
