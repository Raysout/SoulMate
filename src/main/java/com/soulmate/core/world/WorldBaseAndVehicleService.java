package com.soulmate.core.world;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.ChestCategory;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.core.brain.GazeController;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * World-level service for everyday survival cooperation:
 * physical base-chest unloading (preserving gear &amp; self-care reserves),
 * finding &amp; sleeping in nearby unoccupied beds, and boarding boats/minecarts with the owner.
 */
public final class WorldBaseAndVehicleService {
	private static final double CHEST_REACH_SQ = 4.5 * 4.5;
	private static final double BED_REACH_SQ = 3.8 * 3.8;
	private static final double VEHICLE_MOUNT_REACH_SQ = 4.5 * 4.5;

	private WorldBaseAndVehicleService() {
	}

	/**
	 * Deposits non-essential surplus loot from the companion's 26-slot backpack into {@code chestPos}
	 * (requires standing within physical reach {@code <= 4.5} blocks).
	 * Strictly preserves weapons, tools, armor, shields, bows/arrows, torches, and self-care food/scaffold reserves.
	 */
	public static int depositSurplusToChest(CompanionEntity entity, ServerLevel level, BlockPos chestPos) {
		if (!WorldPermissionService.canAccessContainer(entity, level, chestPos)) {
			return 0;
		}
		if (entity.distanceToSqr(chestPos.getX() + 0.5, chestPos.getY() + 0.5, chestPos.getZ() + 0.5) > CHEST_REACH_SQ) {
			return 0;
		}
		if (!level.isLoaded(chestPos) || !(level.getBlockEntity(chestPos) instanceof Container container)) {
			return 0;
		}

		InventoryComponent inv = entity.inventory();
		int edibleReserveLeft = InventoryComponent.RESERVE_EDIBLE_ITEMS;
		int scaffoldReserveLeft = InventoryComponent.RESERVE_SCAFFOLD_BLOCKS;
		int movedTotal = 0;

		for (int i = 0; i < InventoryComponent.SIZE; i++) {
			ItemStack stack = inv.getSlot(i);
			if (stack.isEmpty() || ItemPolicy.isEssentialGear(stack)) {
				continue;
			}
			int keepCount = 0;
			if (ItemPolicy.isEdible(stack) && edibleReserveLeft > 0) {
				keepCount = Math.min(stack.getCount(), edibleReserveLeft);
				edibleReserveLeft -= keepCount;
			} else if (ItemPolicy.isDisposableBuildingBlock(stack) && scaffoldReserveLeft > 0) {
				keepCount = Math.min(stack.getCount(), scaffoldReserveLeft);
				scaffoldReserveLeft -= keepCount;
			}
			int movable = stack.getCount() - keepCount;
			if (movable <= 0) {
				continue;
			}

			ItemStack toStore = stack.copyWithCount(movable);
			int inserted = insertIntoContainer(container, toStore);
			if (inserted > 0) {
				stack.shrink(inserted);
				if (stack.isEmpty()) {
					inv.setSlot(i, ItemStack.EMPTY);
				}
				movedTotal += inserted;
			}
		}

		if (movedTotal > 0) {
			container.setChanged();
			inspectAndRememberChest(entity, level, chestPos);
			entity.brain().gaze().request(
					GazeController.Priority.INTERACT_AND_TOSS,
					chestPos.getX() + 0.5, chestPos.getY() + 0.5, chestPos.getZ() + 0.5,
					6L, level.getGameTime());
			level.playSound(null, chestPos, SoundEvents.CHEST_CLOSE, SoundSource.NEUTRAL, 0.45f, 1.0f);
			entity.navigationService().setLastTacticalNote("deposited_surplus_to_chest");
		}
		return movedTotal;
	}

	/**
	 * Inspects a loaded container and records its thematic {@link ChestCategory} contents into
	 * dimension-aware {@code SpatialMemory} so future tool lookups and surplus deposits target the right chest.
	 */
	public static Set<ChestCategory> inspectAndRememberChest(
			CompanionEntity entity, ServerLevel level, BlockPos chestPos) {
		if (!WorldPermissionService.canAccessContainer(entity, level, chestPos)) {
			return Set.of();
		}
		if (!level.isLoaded(chestPos) || !(level.getBlockEntity(chestPos) instanceof Container container)) {
			return Set.of();
		}
		EnumSet<ChestCategory> cats = EnumSet.noneOf(ChestCategory.class);
		int size = container.getContainerSize();
		for (int i = 0; i < size; i++) {
			ItemStack stack = container.getItem(i);
			if (!stack.isEmpty()) {
				cats.add(ItemPolicy.classifyChestCategory(stack));
			}
		}
		entity.brain().spatialMemory().rememberChest(
				new BlockPos3i(chestPos.getX(), chestPos.getY(), chestPos.getZ()),
				cats,
				level.getGameTime());
		return cats;
	}

	/**
	 * Computes the dominant {@link ChestCategory} among non-essential surplus stacks currently carried
	 * by the companion, enabling thematic chest selection during autonomous unloading.
	 */
	public static ChestCategory dominantSurplusCategory(CompanionEntity entity) {
		InventoryComponent inv = entity.inventory();
		EnumMap<ChestCategory, Integer> counts = new EnumMap<>(ChestCategory.class);
		int edibleReserveLeft = InventoryComponent.RESERVE_EDIBLE_ITEMS;
		int scaffoldReserveLeft = InventoryComponent.RESERVE_SCAFFOLD_BLOCKS;
		for (int i = 0; i < InventoryComponent.SIZE; i++) {
			ItemStack stack = inv.getSlot(i);
			if (stack.isEmpty() || ItemPolicy.isEssentialGear(stack)) {
				continue;
			}
			int keep = 0;
			if (ItemPolicy.isEdible(stack) && edibleReserveLeft > 0) {
				keep = Math.min(stack.getCount(), edibleReserveLeft);
				edibleReserveLeft -= keep;
			} else if (ItemPolicy.isDisposableBuildingBlock(stack) && scaffoldReserveLeft > 0) {
				keep = Math.min(stack.getCount(), scaffoldReserveLeft);
				scaffoldReserveLeft -= keep;
			}
			int movable = stack.getCount() - keep;
			if (movable <= 0) {
				continue;
			}
			ChestCategory cat = ItemPolicy.classifyChestCategory(stack);
			counts.merge(cat, movable, Integer::sum);
		}
		ChestCategory best = ChestCategory.MISC;
		int bestWeight = 0;
		for (var entry : counts.entrySet()) {
			if (entry.getKey() == ChestCategory.MISC) {
				continue;
			}
			if (entry.getValue() > bestWeight) {
				bestWeight = entry.getValue();
				best = entry.getKey();
			}
		}
		return best;
	}

	private static int insertIntoContainer(Container container, ItemStack incoming) {
		int originalCount = incoming.getCount();
		int size = container.getContainerSize();
		// Pass 1: stack onto matching partial stacks
		for (int s = 0; s < size && !incoming.isEmpty(); s++) {
			ItemStack existing = container.getItem(s);
			if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, incoming)) {
				int maxStack = Math.min(existing.getMaxStackSize(), container.getMaxStackSize());
				int space = maxStack - existing.getCount();
				if (space > 0) {
					int add = Math.min(space, incoming.getCount());
					existing.grow(add);
					incoming.shrink(add);
				}
			}
		}
		// Pass 2: place into empty slots
		for (int s = 0; s < size && !incoming.isEmpty(); s++) {
			if (container.getItem(s).isEmpty() && container.canPlaceItem(s, incoming)) {
				int maxStack = Math.min(incoming.getMaxStackSize(), container.getMaxStackSize());
				int add = Math.min(maxStack, incoming.getCount());
				container.setItem(s, incoming.split(add));
			}
		}
		return originalCount - incoming.getCount();
	}

	/**
	 * Finds the nearest unoccupied bed head block within {@code radius} (checking remembered {@code BED} anchor first).
	 */
	public static Optional<BlockPos3i> findNearestFreeBed(CompanionEntity entity, ServerLevel level, int radius) {
		var knownBed = entity.brain().spatialMemory().anchorOf(PointOfInterest.Kind.BED);
		if (knownBed.isPresent()) {
			BlockPos3i b = knownBed.get();
			BlockPos head = resolveFreeBedHead(level, new BlockPos(b.x(), b.y(), b.z()));
			if (head != null && entity.distanceToSqr(head.getX() + 0.5, head.getY() + 0.5, head.getZ() + 0.5) <= radius * radius * 2.0) {
				return Optional.of(new BlockPos3i(head.getX(), head.getY(), head.getZ()));
			}
		}

		BlockPos origin = entity.blockPosition();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		BlockPos best = null;
		int bestDistSq = Integer.MAX_VALUE;
		int checks = 0;
		for (int ring = 1; ring <= radius && checks < 256; ring++) {
			for (int dy = -2; dy <= 2 && checks < 256; dy++) {
				for (int dx = -ring; dx <= ring && checks < 256; dx++) {
					for (int dz = -ring; dz <= ring && checks < 256; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
							continue;
						}
						int dSq = dx * dx + dy * dy + dz * dz;
						if (dSq >= bestDistSq) {
							continue;
						}
						checks++;
						cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
						if (!level.isLoaded(cursor)) {
							continue;
						}
						BlockPos head = resolveFreeBedHead(level, cursor);
						if (head != null) {
							bestDistSq = dSq;
							best = head.immutable();
						}
					}
				}
			}
		}
		if (best != null) {
			BlockPos3i found = new BlockPos3i(best.getX(), best.getY(), best.getZ());
			entity.brain().spatialMemory().rememberAnchor(PointOfInterest.Kind.BED, found, level.getGameTime());
			return Optional.of(found);
		}
		return Optional.empty();
	}

	private static BlockPos resolveFreeBedHead(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(BlockTags.BEDS) || !(state.getBlock() instanceof BedBlock)) {
			return null;
		}
		if (state.hasProperty(BedBlock.PART) && state.getValue(BedBlock.PART) != BedPart.HEAD) {
			return null;
		}
		if (state.hasProperty(BedBlock.OCCUPIED) && state.getValue(BedBlock.OCCUPIED)) {
			return null;
		}
		return pos;
	}

	/**
	 * Physically enters sleep on an unoccupied bed head block within reach ({@code <= 3.8} blocks).
	 */
	public static boolean startSleepingAt(CompanionEntity entity, ServerLevel level, BlockPos bedPos) {
		if (entity.isSleeping()) {
			return true;
		}
		if (entity.distanceToSqr(bedPos.getX() + 0.5, bedPos.getY() + 0.5, bedPos.getZ() + 0.5) > BED_REACH_SQ) {
			return false;
		}
		if (resolveFreeBedHead(level, bedPos) == null) {
			return false;
		}
		entity.navigationService().clear();
		entity.getNavigation().stop();
		boolean started = entity.startSleeping(bedPos);
		if (started) {
			entity.navigationService().setLastTacticalNote("sleeping_in_bed");
		}
		return started;
	}

	public static boolean isOwnerRidingCoopVehicle(ServerPlayer owner) {
		if (owner == null || !owner.isPassenger()) {
			return false;
		}
		Entity vehicle = owner.getVehicle();
		return vehicle instanceof AbstractBoat || vehicle instanceof AbstractMinecart;
	}

	/**
	 * Resolves the cooperative vehicle for the companion to board:
	 * the owner's own {@link AbstractBoat} (if a second seat is open) or the nearest empty {@link AbstractMinecart}.
	 */
	public static Optional<Entity> findCoopVehicle(CompanionEntity entity, ServerLevel level, ServerPlayer owner) {
		if (owner == null || !owner.isPassenger()) {
			return Optional.empty();
		}
		Entity ownerVehicle = owner.getVehicle();
		if (ownerVehicle instanceof AbstractBoat boat) {
			if (boat.isAlive() && (boat.hasPassenger(entity) || boat.getPassengers().size() < 2)) {
				return Optional.of(boat);
			}
			return Optional.empty();
		}
		if (ownerVehicle instanceof AbstractMinecart ownerCart) {
			if (entity.getVehicle() instanceof AbstractMinecart currentCart && currentCart.isAlive()) {
				return Optional.of(currentCart);
			}
			AABB box = owner.getBoundingBox().inflate(8.0, 3.0, 8.0);
			List<AbstractMinecart> carts = level.getEntitiesOfClass(
					AbstractMinecart.class,
					box,
					c -> c.isAlive() && c != ownerCart && c.getPassengers().isEmpty());
			AbstractMinecart best = null;
			double bestDistSq = Double.POSITIVE_INFINITY;
			for (int i = 0; i < carts.size(); i++) {
				AbstractMinecart c = carts.get(i);
				double dSq = entity.distanceToSqr(c);
				if (dSq < bestDistSq) {
					bestDistSq = dSq;
					best = c;
				}
			}
			return Optional.ofNullable(best);
		}
		return Optional.empty();
	}

	public static Optional<BlockPos3i> findCoopVehiclePos(CompanionEntity entity, ServerLevel level, ServerPlayer owner) {
		return findCoopVehicle(entity, level, owner)
				.map(v -> new BlockPos3i(v.getBlockX(), v.getBlockY(), v.getBlockZ()));
	}

	public static boolean mountCoopVehicle(CompanionEntity entity, ServerLevel level, ServerPlayer owner) {
		if (entity.isPassenger()) {
			return true;
		}
		Optional<Entity> vehicleOpt = findCoopVehicle(entity, level, owner);
		if (vehicleOpt.isEmpty()) {
			return false;
		}
		Entity vehicle = vehicleOpt.get();
		if (entity.distanceToSqr(vehicle) > VEHICLE_MOUNT_REACH_SQ) {
			return false;
		}
		entity.navigationService().clear();
		entity.getNavigation().stop();
		boolean mounted = entity.startRiding(vehicle);
		if (mounted) {
			entity.navigationService().setLastTacticalNote("mounted_coop_vehicle");
		}
		return mounted;
	}
}
