package com.soulmate.core.world;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Optional;

/**
 * Physically honest Mini-GOAP chest tool discovery and borrowing service.
 */
public final class WorldChestToolService {
	private static final double CHEST_PHYSICAL_REACH_SQ = 4.5 * 4.5;

	private WorldChestToolService() {
	}

	public static Optional<BlockPos3i> findChestWithHarvestTool(
			CompanionEntity entity, ServerLevel level, BlockPos targetPos) {
		BlockState targetState = level.getBlockState(targetPos);
		if (targetState.isAir()) {
			return Optional.empty();
		}
		long now = level.getGameTime();
		BlockPos3i myPos = new BlockPos3i(entity.getBlockX(), entity.getBlockY(), entity.getBlockZ());
		List<BlockPos3i> rememberedToolChests = entity.brain().spatialMemory().findToolChests(myPos, 16.0, now);
		for (int i = 0; i < rememberedToolChests.size(); i++) {
			BlockPos3i c = rememberedToolChests.get(i);
			BlockPos chestPos = new BlockPos(c.x(), c.y(), c.z());
			if (WorldPermissionService.canAccessContainer(entity, level, chestPos)
					&& findBestToolSlot(level, chestPos, targetState) >= 0) {
				WorldBaseAndVehicleService.inspectAndRememberChest(entity, level, chestPos);
				return Optional.of(c);
			}
		}
		// Never raid arbitrary unremembered containers unless explicitly enabled in config
		if (!SoulMateConfig.current().allowUnrememberedChestBorrowing()) {
			return Optional.empty();
		}
		BlockPos origin = entity.blockPosition();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int checks = 0;
		for (int ring = 1; ring <= 6 && checks < 256; ring++) {
			for (int dy = -2; dy <= 2 && checks < 256; dy++) {
				for (int dx = -ring; dx <= ring && checks < 256; dx++) {
					for (int dz = -ring; dz <= ring && checks < 256; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
							continue;
						}
						checks++;
						cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
						if (WorldPermissionService.canAccessContainer(entity, level, cursor)
								&& findBestToolSlot(level, cursor, targetState) >= 0) {
							BlockPos foundPos = cursor.immutable();
							WorldBaseAndVehicleService.inspectAndRememberChest(entity, level, foundPos);
							return Optional.of(new BlockPos3i(foundPos.getX(), foundPos.getY(), foundPos.getZ()));
						}
					}
				}
			}
		}
		return Optional.empty();
	}

	public static boolean takeHarvestToolFromChest(
			CompanionEntity entity, ServerLevel level, BlockPos containerPos, BlockPos targetPos) {
		return borrowHarvestToolFromChest(entity, level, containerPos, targetPos).isPresent();
	}

	public static Optional<String> borrowHarvestToolFromChest(
			CompanionEntity entity, ServerLevel level, BlockPos containerPos, BlockPos targetPos) {
		if (!WorldPermissionService.canAccessContainer(entity, level, containerPos)) {
			return Optional.empty();
		}
		if (entity.distanceToSqr(containerPos.getX() + 0.5, containerPos.getY() + 0.5, containerPos.getZ() + 0.5)
				> CHEST_PHYSICAL_REACH_SQ) {
			return Optional.empty();
		}
		BlockState targetState = level.getBlockState(targetPos);
		if (targetState.isAir()) {
			return Optional.empty();
		}
		return tryPullBestToolFromContainer(entity, level, containerPos, targetState);
	}

	public static boolean returnBorrowedToolToChest(
			CompanionEntity entity, ServerLevel level, BlockPos containerPos, String borrowedItemId) {
		if (borrowedItemId == null || borrowedItemId.isBlank()
				|| !WorldPermissionService.canAccessContainer(entity, level, containerPos)) {
			return false;
		}
		if (entity.distanceToSqr(containerPos.getX() + 0.5, containerPos.getY() + 0.5, containerPos.getZ() + 0.5)
				> CHEST_PHYSICAL_REACH_SQ) {
			return false;
		}
		if (!level.isLoaded(containerPos) || !(level.getBlockEntity(containerPos) instanceof Container container)) {
			return false;
		}
		int emptySlot = findFirstEmptySlot(container);
		if (emptySlot < 0) {
			return false;
		}
		ItemStack main = entity.getMainHandItem();
		if (!main.isEmpty() && matchesItemId(main, borrowedItemId)) {
			container.setItem(emptySlot, main.copy());
			entity.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			container.setChanged();
			entity.navigationService().setLastTacticalNote("returned_tool_to_chest");
			level.playSound(null, containerPos, SoundEvents.CHEST_CLOSE, SoundSource.NEUTRAL, 0.45f, 1.0f);
			return true;
		}
		for (int i = 0; i < com.soulmate.core.component.InventoryComponent.SIZE; i++) {
			ItemStack slotStack = entity.inventory().getSlot(i);
			if (!slotStack.isEmpty() && matchesItemId(slotStack, borrowedItemId)) {
				container.setItem(emptySlot, slotStack.copy());
				entity.inventory().setSlot(i, ItemStack.EMPTY);
				container.setChanged();
				entity.navigationService().setLastTacticalNote("returned_tool_to_chest");
				level.playSound(null, containerPos, SoundEvents.CHEST_CLOSE, SoundSource.NEUTRAL, 0.45f, 1.0f);
				return true;
			}
		}
		return false;
	}

	private static int findFirstEmptySlot(Container container) {
		int size = container.getContainerSize();
		for (int i = 0; i < size; i++) {
			if (container.getItem(i).isEmpty()) {
				return i;
			}
		}
		return -1;
	}

	private static boolean matchesItemId(ItemStack stack, String itemId) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(itemId);
	}

	private static int findBestToolSlot(ServerLevel level, BlockPos containerPos, BlockState targetState) {
		if (!level.isLoaded(containerPos) || !(level.getBlockEntity(containerPos) instanceof Container container)) {
			return -1;
		}
		int bestSlot = -1;
		float bestScore = 0.0f;
		int size = container.getContainerSize();
		for (int i = 0; i < size; i++) {
			ItemStack stack = container.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (targetState.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(targetState)) {
				continue;
			}
			float score = ItemPolicy.scoreTool(stack, targetState);
			if (score > bestScore && score > 1.5f) {
				bestScore = score;
				bestSlot = i;
			}
		}
		return bestSlot;
	}

	private static Optional<String> tryPullBestToolFromContainer(
			CompanionEntity entity, ServerLevel level, BlockPos containerPos, BlockState targetState) {
		int bestSlot = findBestToolSlot(level, containerPos, targetState);
		if (bestSlot < 0 || !(level.getBlockEntity(containerPos) instanceof Container container)) {
			return Optional.empty();
		}
		ItemStack taken = container.removeItem(bestSlot, 1);
		if (taken.isEmpty()) {
			return Optional.empty();
		}
		String borrowedId = BuiltInRegistries.ITEM.getKey(taken.getItem()).toString();
		container.setChanged();
		ItemStack leftover = entity.inventory().addItem(taken);
		if (!leftover.isEmpty()) {
			ItemStack oldMain = entity.getMainHandItem();
			entity.setItemSlot(EquipmentSlot.MAINHAND, leftover);
			if (!oldMain.isEmpty()) {
				container.setItem(bestSlot, oldMain);
				container.setChanged();
			}
		} else {
			entity.inventory().equipBestToolFor(entity, targetState);
		}
		entity.navigationService().setLastTacticalNote("acquired_tool_from_chest");
		level.playSound(null, containerPos, SoundEvents.CHEST_OPEN, SoundSource.NEUTRAL, 0.45f, 1.05f);
		return Optional.of(borrowedId);
	}
}
