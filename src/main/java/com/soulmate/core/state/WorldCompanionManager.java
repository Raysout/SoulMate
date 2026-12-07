package com.soulmate.core.state;

import com.mojang.serialization.Codec;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.LongTermMemory;
import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.SkinRef;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.BrainMemoryCodecs;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.util.ServerTaskScheduler;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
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

	public void syncRuntimeState(CompanionEntity companion, ServerLevel level) {
		UUID ownerUuid = companion.ownerUuid();
		if (ownerUuid == null) {
			return;
		}
		CompanionRecord existing = records.get(ownerUuid);
		if (existing == null || existing.isRespawning() || !existing.companionUuid().equals(companion.getUUID())) {
			return;
		}
		GlobalPos pos = GlobalPos.of(level.dimension(), companion.blockPosition());
		MindState mindSnap = companion.mindState().snapshot();
		CompanionVitals vitalsSnap = companion.vitals().snapshot();
		PersonalityProfile personality = companion.brain().personality();
		BrainMemoryCodecs.SpatialSnapshot spatialSnap =
				BrainMemoryCodecs.SpatialSnapshot.from(companion.brain().spatialMemory());
		LongTermMemory.Snapshot longTermSnap = companion.brain().longTermMemory().snapshot();
		Map<String, String> modulesSnap = companion.brain().memoryStore().encodeAll(false);
		if (existing.lastPos().isPresent() && existing.lastPos().get().equals(pos)
				&& existing.mindState().equals(mindSnap)
				&& existing.vitals().equals(vitalsSnap)
				&& existing.stance() == companion.stance()
				&& existing.personality().equals(personality)
				&& existing.spatialMemory().equals(spatialSnap)
				&& existing.longTermMemory().equals(longTermSnap)
				&& existing.memoryModules().equals(modulesSnap)) {
			return;
		}
		records.put(ownerUuid, existing
				.withLastPos(pos)
				.withMindState(mindSnap)
				.withVitals(vitalsSnap)
				.withStance(companion.stance())
				.withBrainMemory(personality, spatialSnap, longTermSnap, modulesSnap));
		setDirty();
	}

	public void updateStance(UUID ownerUuid, CompanionStance stance) {
		CompanionRecord existing = records.get(ownerUuid);
		if (existing == null || stance == null) {
			return;
		}
		if (existing.stance() == stance) {
			return;
		}
		records.put(ownerUuid, existing.withStance(stance));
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

	public CompanionEntity onPlayerJoinDelayed(ServerPlayer player) {
		CompanionEntity companion = ensureCompanionForPlayer(player);
		if (companion != null && !companion.profile().configured()) {
			SoulMateNetworking.sendOpenOnboarding(player, companion);
		}
		return companion;
	}

	public CompanionEntity ensureCompanionForPlayer(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		UUID playerUuid = player.getUUID();
		CompanionRecord record = records.get(playerUuid);
		long gameTime = server.overworld().getGameTime();

		CompanionEntity companion;
		if (record == null) {
			companion = spawnNewGeneration(
					player, 1, ProfileComponent.DEFAULT_UNCONFIGURED, MindState.DEFAULT, CompanionVitals.DEFAULT,
					CompanionStance.FOLLOW, PersonalityProfile.BALANCED,
					BrainMemoryCodecs.SpatialSnapshot.EMPTY, LongTermMemory.Snapshot.EMPTY, Map.of());
		} else if (record.isRespawning()) {
			if (gameTime >= record.respawnAtGameTime()) {
				companion = spawnNewGeneration(
						player, record.generationId() + 1, record.profile(), record.mindState(), CompanionVitals.DEFAULT,
						record.stance(), record.personality(), record.spatialMemory(),
						record.longTermMemory(), record.memoryModules());
			} else {
				int remaining = (int) Math.min(Integer.MAX_VALUE, record.respawnAtGameTime() - gameTime);
				scheduleRespawn(playerUuid, remaining);
				return null;
			}
		} else {
			Optional<CompanionEntity> loaded = findLoadedCompanion(server, playerUuid);
			if (loaded.isPresent()) {
				companion = loaded.get();
				companion.applyProfile(record.profile());
			} else {
				companion = spawnNewGeneration(
						player, record.generationId() + 1, record.profile(), record.mindState(), record.vitals(),
						record.stance(), record.personality(), record.spatialMemory(),
						record.longTermMemory(), record.memoryModules());
			}
		}

		SoulMateNetworking.sendProfileSync(player, companion);
		return companion;
	}

	public void applyProfileUpdate(ServerPlayer owner, ProfileComponent requested) {
		CompanionEntity companion = ensureCompanionForPlayer(owner);
		if (companion == null) {
			return;
		}
		if (!owner.getUUID().equals(companion.ownerUuid())) {
			return;
		}

		SoulMateRegistriesImpl registries = SoulMateRegistriesImpl.instance();
		GenderProfile validGender = registries.genderProfiles().getOrDefault(requested.genderId());
		Identifier voicePackId = validateVoicePackId(requested.voicePackId(), validGender, registries);
		Identifier skinSourceId = registries.skinSources().get(requested.skinRef().sourceId()).isPresent()
				? requested.skinRef().sourceId()
				: ProfileComponent.SKIN_SOURCE_PRESET;

		ProfileComponent validated = new ProfileComponent(
				requested.name(),
				validGender.id(),
				voicePackId,
				new SkinRef(skinSourceId, requested.skinRef().value(), requested.skinRef().modelType()),
				true);

		companion.applyProfile(validated);
		CompanionRecord existing = records.get(owner.getUUID());
		if (existing != null) {
			records.put(owner.getUUID(), existing.withProfile(validated));
			setDirty();
		}

		SoulMateNetworking.broadcastProfileSync(companion);
		CompanionVoiceService.play(companion, VoiceEvent.GREETING);
		SoulMateMod.LOGGER.info(
				"Updated profile for {}'s companion: name='{}', gender={}, voice={}, skin={}:{} ({})",
				owner.getName().getString(),
				validated.name(),
				validated.genderId(),
				validated.voicePackId(),
				validated.skinRef().sourceId(),
				validated.skinRef().value(),
				validated.skinRef().modelType());
	}

	public CompanionEntity recallCompanion(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		UUID playerUuid = player.getUUID();
		CompanionRecord record = records.get(playerUuid);
		Vec3 safePos = findSafeSpawnPosition(player);

		if (record == null) {
			return spawnNewGeneration(
					player, 1, ProfileComponent.DEFAULT_UNCONFIGURED, MindState.DEFAULT, CompanionVitals.DEFAULT,
					CompanionStance.FOLLOW, PersonalityProfile.BALANCED,
					BrainMemoryCodecs.SpatialSnapshot.EMPTY, LongTermMemory.Snapshot.EMPTY, Map.of());
		}
		if (record.isRespawning()) {
			return spawnNewGeneration(
					player, record.generationId() + 1, record.profile(), record.mindState(), CompanionVitals.DEFAULT,
					record.stance(), record.personality(), record.spatialMemory(),
					record.longTermMemory(), record.memoryModules());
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
						targetLevel, safePos.x, safePos.y, safePos.z, Set.of(), player.getYRot(), 0.0f, false);
			}
			if (companion.stance() == CompanionStance.STAY) {
				BlockPos recalledBlock = BlockPos.containing(safePos);
				companion.applyStance(CompanionStance.STAY,
						new BlockPos3i(recalledBlock.getX(), recalledBlock.getY(), recalledBlock.getZ()));
			}
			updateLastKnownPosition(playerUuid, GlobalPos.of(targetLevel.dimension(), BlockPos.containing(safePos)));
			SoulMateNetworking.broadcastProfileSync(companion);
			return companion;
		}

		return spawnNewGeneration(
				player, record.generationId() + 1, record.profile(), record.mindState(), record.vitals(),
				record.stance(), record.personality(), record.spatialMemory(),
				record.longTermMemory(), record.memoryModules());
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
		records.put(ownerUuid, existing
				.withProfile(companion.profile())
				.withMindState(companion.mindState().snapshot())
				.withStance(companion.stance())
				.withBrainMemory(
						companion.brain().personality(),
						BrainMemoryCodecs.SpatialSnapshot.from(companion.brain().spatialMemory()),
						companion.brain().longTermMemory().snapshot(),
						companion.brain().memoryStore().encodeAll(true))
				.asRespawning(respawnAt));
		setDirty();
		scheduleRespawn(ownerUuid, RESPAWN_COOLDOWN_TICKS);
	}

	public void onPlayerChangedDimension(ServerPlayer player) {
		UUID playerUuid = player.getUUID();
		CompanionRecord existing = records.get(playerUuid);
		if (existing != null && existing.stance() == CompanionStance.STAY) {
			return;
		}
		ServerTaskScheduler.schedule(5, server -> {
			ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
			if (current != null && !current.isRemoved()) {
				CompanionRecord latest = records.get(playerUuid);
				if (latest == null || latest.stance() != CompanionStance.STAY) {
					recallCompanion(current);
				}
			}
		});
	}

	private static Identifier validateVoicePackId(
			Identifier requestedId, GenderProfile validGender, SoulMateRegistriesImpl registries) {
		if (registries.voicePacks().get(requestedId).isPresent()) {
			return requestedId;
		}
		// Allow client-local custom voice pack IDs (e.g., soulmate:custom_voice/<folder>)
		if (SoulMateMod.MOD_ID.equals(requestedId.getNamespace())
				&& requestedId.getPath().startsWith(CustomVoicePackLoader.CUSTOM_PREFIX)) {
			return requestedId;
		}
		return validGender.defaultVoicePackId();
	}

	private void scheduleRespawn(UUID playerUuid, int delayTicks) {
		ServerTaskScheduler.schedule(Math.max(1, delayTicks), server -> {
			ServerPlayer owner = server.getPlayerList().getPlayer(playerUuid);
			if (owner != null && !owner.isRemoved()) {
				WorldCompanionManager.get(server).ensureCompanionForPlayer(owner);
			}
		});
	}

	private CompanionEntity spawnNewGeneration(
			ServerPlayer player,
			int generationId,
			ProfileComponent profile,
			MindState mindState,
			CompanionVitals vitals,
			CompanionStance stance,
			PersonalityProfile personality,
			BrainMemoryCodecs.SpatialSnapshot spatialMemory,
			LongTermMemory.Snapshot longTermMemory,
			Map<String, String> memoryModules) {
		ServerLevel level = player.level();
		Vec3 spawnPos = findSafeSpawnPosition(player);
		CompanionStance resolvedStance = stance != null ? stance : CompanionStance.FOLLOW;
		PersonalityProfile resolvedPersonality = personality != null ? personality : PersonalityProfile.BALANCED;
		BrainMemoryCodecs.SpatialSnapshot resolvedSpatial =
				spatialMemory != null ? spatialMemory : BrainMemoryCodecs.SpatialSnapshot.EMPTY;
		LongTermMemory.Snapshot resolvedLongTerm =
				longTermMemory != null ? longTermMemory : LongTermMemory.Snapshot.EMPTY;
		Map<String, String> resolvedModules =
				memoryModules != null ? Map.copyOf(memoryModules) : Map.of();

		CompanionEntity companion = new CompanionEntity(SoulMateEntities.COMPANION, level);
		companion.bindToOwner(player.getUUID(), generationId);
		companion.applyProfile(profile);
		companion.mindState().apply(mindState);
		companion.vitals().apply(vitals);
		companion.brain().setPersonality(resolvedPersonality);
		resolvedSpatial.applyTo(companion.brain().spatialMemory());
		companion.brain().longTermMemory().applySnapshot(resolvedLongTerm);
		companion.brain().loadMemoryModules(resolvedModules);
		companion.snapTo(spawnPos.x, spawnPos.y, spawnPos.z, player.getYRot(), 0.0f);
		BlockPos spawnBlock = BlockPos.containing(spawnPos);
		companion.applyStance(
				resolvedStance,
				resolvedStance == CompanionStance.STAY
						? new BlockPos3i(spawnBlock.getX(), spawnBlock.getY(), spawnBlock.getZ())
						: null);

		CompanionRecord record = new CompanionRecord(
				player.getUUID(),
				companion.getUUID(),
				generationId,
				Optional.of(GlobalPos.of(level.dimension(), spawnBlock)),
				CompanionRecord.STATE_ALIVE,
				0L,
				profile,
				mindState,
				vitals,
				resolvedStance,
				resolvedPersonality,
				resolvedSpatial,
				resolvedLongTerm,
				resolvedModules);
		records.put(player.getUUID(), record);
		setDirty();

		level.addFreshEntity(companion);
		SoulMateEvents.fireCompanionSpawned(companion.asView());
		SoulMateNetworking.broadcastProfileSync(companion);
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
