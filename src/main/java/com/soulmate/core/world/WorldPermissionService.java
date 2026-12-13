package com.soulmate.core.world;

import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.entity.CompanionEntity;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Centralized anti-griefing &amp; world-permission gate for companion block breaking, placement,
 * container access, and passive item pickup.
 */
public final class WorldPermissionService {
	private WorldPermissionService() {
	}

	public static boolean canBreakBlock(
			CompanionEntity companion, ServerLevel level, BlockPos pos, BlockState state) {
		if (companion == null || level == null || pos == null || state == null || state.isAir()) {
			return false;
		}
		if (!level.isLoaded(pos)) {
			return false;
		}
		if (state.getDestroySpeed(level, pos) < 0.0f) {
			return false;
		}
		if (SoulMateConfig.current().respectMobGriefing() && !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return false;
		}
		ServerPlayer owner = resolveOnlineOwner(companion, level);
		if (owner == null) {
			return false;
		}
		MinecraftServer server = level.getServer();
		if (server.isUnderSpawnProtection(level, pos, owner) || !level.mayInteract(owner, pos)) {
			return false;
		}
		BlockEntity blockEntity = level.getBlockEntity(pos);
		return PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, owner, pos, state, blockEntity);
	}

	public static boolean canPlaceBlock(CompanionEntity companion, ServerLevel level, BlockPos pos) {
		if (companion == null || level == null || pos == null || !level.isLoaded(pos)) {
			return false;
		}
		if (SoulMateConfig.current().respectMobGriefing() && !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return false;
		}
		ServerPlayer owner = resolveOnlineOwner(companion, level);
		if (owner == null) {
			return false;
		}
		MinecraftServer server = level.getServer();
		if (server.isUnderSpawnProtection(level, pos, owner) || !level.mayInteract(owner, pos)) {
			return false;
		}
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
		return UseBlockCallback.EVENT.invoker().interact(owner, level, InteractionHand.MAIN_HAND, hit) != InteractionResult.FAIL;
	}

	public static boolean canInteractBlock(CompanionEntity companion, ServerLevel level, BlockPos pos) {
		if (companion == null || level == null || pos == null || !level.isLoaded(pos)) {
			return false;
		}
		ServerPlayer owner = resolveOnlineOwner(companion, level);
		if (owner == null) {
			return false;
		}
		MinecraftServer server = level.getServer();
		if (server.isUnderSpawnProtection(level, pos, owner) || !level.mayInteract(owner, pos)) {
			return false;
		}
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
		return UseBlockCallback.EVENT.invoker().interact(owner, level, InteractionHand.MAIN_HAND, hit) != InteractionResult.FAIL;
	}

	public static boolean canAccessContainer(CompanionEntity companion, ServerLevel level, BlockPos pos) {
		if (!SoulMateConfig.current().allowAutoContainerAccess()) {
			return false;
		}
		if (companion == null || level == null || pos == null || !level.isLoaded(pos)) {
			return false;
		}
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof Container)) {
			return false;
		}
		ServerPlayer owner = resolveOnlineOwner(companion, level);
		if (owner == null) {
			return false;
		}
		MinecraftServer server = level.getServer();
		if (server.isUnderSpawnProtection(level, pos, owner) || !level.mayInteract(owner, pos)) {
			return false;
		}
		if (be instanceof BaseContainerBlockEntity lockedContainer && !lockedContainer.canOpen(owner)) {
			return false;
		}
		return true;
	}

	public static boolean isSafeForPassivePickup(CompanionEntity companion, ServerLevel level, ItemEntity item) {
		if (companion == null || level == null || item == null || !item.isAlive()) {
			return false;
		}
		// Never steal drops thrown by another player on multiplayer servers
		if (item.getOwner() instanceof Player thrower) {
			UUID ownerUuid = companion.ownerUuid();
			if (ownerUuid == null || !ownerUuid.equals(thrower.getUUID())) {
				return false;
			}
		}
		// Never interfere with hopper-based farms / item sorters
		BlockPos below = item.blockPosition().below();
		if (level.isLoaded(below) && level.getBlockState(below).is(Blocks.HOPPER)) {
			return false;
		}
		return true;
	}

	private static ServerPlayer resolveOnlineOwner(CompanionEntity companion, ServerLevel level) {
		UUID ownerUuid = companion.ownerUuid();
		if (ownerUuid == null) {
			return null;
		}
		return level.getServer().getPlayerList().getPlayer(ownerUuid);
	}
}
