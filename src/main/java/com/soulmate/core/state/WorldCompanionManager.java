package com.soulmate.core.state;

import com.mojang.serialization.Codec;
import com.soulmate.SoulMateMod;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.util.ServerTaskScheduler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * World-level persistence and lifecycle manager mapping each Player UUID to their single Companion.
 * Prevents duplicates across unloaded chunks via monotonic generation IDs.
 */
public final class WorldCompanionManager extends SavedData {
	public static final int JOIN_SPAWN_DELAY_TICKS = 10;
	public static final int RESPAWN_COOLDOWN_TICKS = 100;

	private static final Codec<WorldCompanionManager> CODEC = CompanionRecord.CODEC.listOf()
			.fieldOf("companions")
			.xmap(WorldCompanionManager::fromList, WorldCompanionManager::toList)
			.codec();

	private static final SavedDataType<WorldCompanionManager> DATA_TYPE = new SavedDataType<>(
			SoulMateMod.id("companions"),
			WorldCompanionManager::new,
			CODEC,
			DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final Map<UUID, CompanionRecord> records = new HashMap<>();

	public WorldCompanionManager() {
	}

	private static WorldCompanionManager fromList(List<CompanionRecord> list) {
		WorldCompanionManager manager = new WorldCompanionManager();
		for (int i = 0; i < list.size(); i++) {
			CompanionRecord record = list.get(i);
			manager.records.put(record.playerUuid(), record);
		}
		return manager;
	}

	private List<CompanionRecord> toList() {
		return new ArrayList<>(records.values());
	}

	public static WorldCompanionManager get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(DATA_TYPE);
	}

	public Optional<CompanionRecord> getRecord(UUID playerUuid) {
		return Optional.ofNullable(records.get(playerUuid));
	}

	public boolean isCurrentGeneration(UUID ownerUuid, UUID entityUuid, int generationId) {
		CompanionRecord record = records.get(ownerUuid);
		if (record == null || record.isRespawning()) {
			return false;
		}
		return record.companionUuid().equals(entityUuid) && record.generationId() == generationId;
	}

	public void updateLastKnownPosition(UUID ownerUuid, GlobalPos pos) {
		CompanionRecord existing = records.get(ownerUuid);
		if (existing == null || existing.isRespawning()) {
			return;
		}
		if (existing.lastPos().isPresent() && existing.lastPos().get().equals(pos)) {
			return;
		}
		records.put(ownerUuid, existing.withLastPos(pos));
		setDirty();
	}

	public Optional<CompanionEntity> findLoadedCompanion(MinecraftServer server, UUID playerUuid) {
		CompanionRecord record = records.get(playerUuid);
		if (record == null || record.isRespawning()) {
			return Optional.empty();
		}
		Entity entity = server.overworld().getEntityInAnyDimension(record.companionUuid());
		if (entity instanceof CompanionEntity companion && !companion.isRemoved() && companion.isAlive()) {
			return Optional.of(companion);
		}
		return Optional.empty();
	}

	public CompanionEntity ensureCompanionForPlayer(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		UUID playerUuid = player.getUUID();
		CompanionRecord record = records.get(playerUuid);
		long gameTime = server.overworld().getGameTime();

		if (record == null) {
			return spawnNewGeneration(player, 1);
		}

		if (record.isRespawning()) {
			if (gameTime >= record.respawnAtGameTime()) {
				return spawnNewGeneration(player, record.generationId() + 1);
			}
			int remaining = (int) Math.min(Integer.MAX_VALUE, record.respawnAtGameTime() - gameTime);
			scheduleRespawn(playerUuid, remaining);
			return null;
		}

		Optional<CompanionEntity> loaded = findLoadedCompanion(server, playerUuid);
		if (loaded.isPresent()) {
			return loaded.get();
		}

		// Companion is not currently loaded (unloaded chunk or missing).
		// If lastPos chunk is NOT loaded, leave it until player recalls or enters its chunk,
		// unless it's in another dimension — in that case, bump generation to recall cleanly.
		if (record.lastPos().isPresent()) {
			GlobalPos lastPos = record.lastPos().get();
			ServerLevel lastLevel = server.getLevel(lastPos.dimension());
			if (lastLevel != null && lastLevel == player.level()
					&& !lastLevel.isLoaded(lastPos.pos())) {
				// Unloaded chunk in the same dimension: bump generation and respawn near owner;
				// any stale copy loading later will self-discard via isCurrentGeneration().
				SoulMateMod.LOGGER.info(
						"Companion for {} was in unloaded chunk {}; recalling with generation {}",
						player.getName().getString(), lastPos.pos(), record.generationId() + 1);
				return spawnNewGeneration(player, record.generationId() + 1);
			}
		}

		SoulMateMod.LOGGER.info(
				"Companion for {} not found in world; respawning with generation {}",
				player.getName().getString(), record.generationId() + 1);
		return spawnNewGeneration(player, record.generationId() + 1);
	}

	public CompanionEntity recallCompanion(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		UUID playerUuid = player.getUUID();
		CompanionRecord record = records.get(playerUuid);
		Vec3 safePos = findSafeSpawnPosition(player);

		if (record == null) {
			return spawnNewGeneration(player, 1);
		}
		if (record.isRespawning()) {
			return spawnNewGeneration(player, record.generationId() + 1);
		}

		Optional<CompanionEntity> loaded = findLoadedCompanion(server, playerUuid);
		if (loaded.isPresent()) {
			CompanionEntity companion = loaded.get();
			ServerLevel targetLevel = player.level();
			if (companion.level() == targetLevel) {
				companion.snapTo(safePos.x, safePos.y, safePos.z, player.getYRot(), 0.0f);
				companion.getNavigation().stop();
			} else {
				companion.teleportTo(
						targetLevel,
						safePos.x, safePos.y, safePos.z,
						Set.of(),
						player.getYRot(), 0.0f,
						false);
			}
			updateLastKnownPosition(playerUuid, GlobalPos.of(targetLevel.dimension(), BlockPos.containing(safePos)));
			return companion;
		}

		return spawnNewGeneration(player, record.generationId() + 1);
	}

	public void onCompanionDied(CompanionEntity companion, ServerLevel level) {
		UUID ownerUuid = companion.ownerUuid();
		if (ownerUuid == null) {
			return;
		}
		CompanionRecord existing = records.get(ownerUuid);
		if (existing == null || !existing.companionUuid().equals(companion.getUUID())) {
			return;
		}
		long respawnAt = level.getServer().overworld().getGameTime() + RESPAWN_COOLDOWN_TICKS;
		records.put(ownerUuid, existing.asRespawning(respawnAt));
		setDirty();
		SoulMateMod.LOGGER.info(
				"Companion {} for owner {} died; scheduled respawn in {} ticks",
				companion.getUUID(), ownerUuid, RESPAWN_COOLDOWN_TICKS);
		scheduleRespawn(ownerUuid, RESPAWN_COOLDOWN_TICKS);
	}

	public void onPlayerChangedDimension(ServerPlayer player) {
		UUID playerUuid = player.getUUID();
		ServerTaskScheduler.schedule(5, server -> {
			ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
			if (current != null && !current.isRemoved()) {
				recallCompanion(current);
			}
		});
	}

	private void scheduleRespawn(UUID playerUuid, int delayTicks) {
		ServerTaskScheduler.schedule(Math.max(1, delayTicks), server -> {
			ServerPlayer owner = server.getPlayerList().getPlayer(playerUuid);
			if (owner != null && !owner.isRemoved()) {
				WorldCompanionManager.get(server).ensureCompanionForPlayer(owner);
			}
		});
	}

	private CompanionEntity spawnNewGeneration(ServerPlayer player, int generationId) {
		ServerLevel level = player.level();
		Vec3 spawnPos = findSafeSpawnPosition(player);

		CompanionEntity companion = new CompanionEntity(SoulMateEntities.COMPANION, level);
		companion.bindToOwner(player.getUUID(), generationId);
		companion.snapTo(spawnPos.x, spawnPos.y, spawnPos.z, player.getYRot(), 0.0f);

		CompanionRecord record = new CompanionRecord(
				player.getUUID(),
				companion.getUUID(),
				generationId,
				Optional.of(GlobalPos.of(level.dimension(), BlockPos.containing(spawnPos))),
				CompanionRecord.STATE_ALIVE,
				0L);
		records.put(player.getUUID(), record);
		setDirty();

		level.addFreshEntity(companion);
		SoulMateEvents.fireCompanionSpawned(companion.asView());
		SoulMateMod.LOGGER.info(
				"Spawned Companion {} (gen {}) for player {} at {}",
				companion.getUUID(), generationId, player.getName().getString(), BlockPos.containing(spawnPos));
		return companion;
	}

	private static Vec3 findSafeSpawnPosition(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos base = player.blockPosition();
		int[][] offsets = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, -2}, {1, 0}, {0, 1}};
		for (int[] offset : offsets) {
			BlockPos candidate = base.offset(offset[0], 0, offset[1]);
			for (int dy = 1; dy >= -2; dy--) {
				BlockPos feet = candidate.offset(0, dy, 0);
				BlockPos head = feet.above();
				BlockPos floor = feet.below();
				if (level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
						&& level.getBlockState(head).getCollisionShape(level, head).isEmpty()
						&& !level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) {
					return new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
				}
			}
		}
		return player.position();
	}
}
