package com.soulmate.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.audio.CustomVoicePackLoader;
import com.soulmate.core.component.BrainMemoryCodecs;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.component.TaskQueueComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.core.entity.SoulMateEntities;
import com.soulmate.core.util.ServerTaskScheduler;
import com.soulmate.core.world.TerrainSafetyHelper;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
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

	private static final Codec<WorldCompanionManager> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			CompanionRecord.CODEC.listOf().fieldOf("companions").forGetter(WorldCompanionManager::toList),
			TaskQueueComponent.Snapshot.MAP_CODEC.optionalFieldOf("task_queues", Map.of()).forGetter(WorldCompanionManager::toTaskQueuesMap)
	).apply(instance, WorldCompanionManager::fromSaved));

	private static final SavedDataType<WorldCompanionManager> DATA_TYPE = new SavedDataType<>(
			SoulMateMod.id("companions"),
			WorldCompanionManager::new,
			CODEC,
			DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final Map<UUID, CompanionRecord> records = new HashMap<>();
	private final Map<UUID, TaskQueueComponent.Snapshot> taskQueues = new HashMap<>();

	public WorldCompanionManager() {
	}

	private static WorldCompanionManager fromSaved(
			List<CompanionRecord> list, Map<UUID, TaskQueueComponent.Snapshot> savedQueues) {
		WorldCompanionManager manager = new WorldCompanionManager();
		for (int i = 0; i < list.size(); i++) {
			CompanionRecord record = list.get(i);
			manager.records.put(record.playerUuid(), record);
		}
		if (savedQueues != null) {
			manager.taskQueues.putAll(savedQueues);
		}
		return manager;
	}

	private List<CompanionRecord> toList() {
		return new ArrayList<>(records.values());
	}

	private Map<UUID, TaskQueueComponent.Snapshot> toTaskQueuesMap() {
		return Map.copyOf(taskQueues);
	}

	public static Codec<WorldCompanionManager> savedDataCodec() {
		return CODEC;
	}

	public Optional<TaskQueueComponent.Snapshot> getSavedTaskQueue(UUID playerUuid) {
		return Optional.ofNullable(taskQueues.get(playerUuid));
	}

	public void putSavedTaskQueue(UUID playerUuid, TaskQueueComponent.Snapshot snapshot) {
		if (playerUuid == null) {
			return;
		}
		if (snapshot == null || (snapshot.activeTask().isEmpty() && snapshot.pending().isEmpty())) {
			if (taskQueues.remove(playerUuid) != null) {
				setDirty();
			}
		} else if (!snapshot.equals(taskQueues.get(playerUuid))) {
			taskQueues.put(playerUuid, snapshot);
			setDirty();
		}
	}

	public static WorldCompanionManager get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(DATA_TYPE);
	}

	public Optional<CompanionRecord> getRecord(UUID playerUuid) {
		return Optional.ofNullable(records.get(playerUuid));
	}

	public boolean isCurrentGeneration(UUID ownerUuid, UUID entityUuid, int generationId) {
		CompanionRecord record = records.get(ownerUuid);
		if (record == null || record.isRespawning() || record.isDismissed()) {
			return false;
		}
		return record.companionUuid().equals(entityUuid) && record.generationId() == generationId;
	}

	public void updateLastKnownPosition(UUID ownerUuid, GlobalPos pos) {
		CompanionRecord existing = records.get(ownerUuid);
		if (existing == null || existing.isRespawning() || existing.isDismissed()) {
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
		if (existing == null || existing.isRespawning() || existing.isDismissed()
				|| !existing.companionUuid().equals(companion.getUUID())) {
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
		CompanionItemsSnapshot itemsSnap = CompanionItemsSnapshot.capture(companion);
		Optional<BlockPos> stayAnchorSnap = companion.stance() == CompanionStance.STAY
				? companion.stayAnchor().map(a -> new BlockPos(a.x(), a.y(), a.z()))
				: Optional.empty();
		TaskQueueComponent.Snapshot queueSnap = companion.taskQueue().snapshot();
		boolean queueChanged = !queueSnap.equals(taskQueues.getOrDefault(ownerUuid, TaskQueueComponent.Snapshot.EMPTY));
		if (queueChanged) {
			putSavedTaskQueue(ownerUuid, queueSnap);
		}
		if (existing.lastPos().isPresent() && existing.lastPos().get().equals(pos)
				&& existing.mindState().equals(mindSnap)
				&& existing.vitals().equals(vitalsSnap)
				&& existing.stance() == companion.stance()
				&& existing.stayAnchor().equals(stayAnchorSnap)
				&& existing.personality().equals(personality)
				&& existing.spatialMemory().equals(spatialSnap)
				&& existing.longTermMemory().equals(longTermSnap)
				&& existing.memoryModules().equals(modulesSnap)
				&& CompanionItemsSnapshot.sameContents(existing.items(), itemsSnap)) {
			return;
		}
		records.put(ownerUuid, existing
				.withLastPos(pos)
				.withMindState(mindSnap)
				.withVitals(vitalsSnap)
				.withStance(companion.stance(), stayAnchorSnap)
				.withBrainMemory(personality, spatialSnap, longTermSnap, modulesSnap)
				.withItems(itemsSnap));
		setDirty();
	}

	public void onCompanionUnloaded(CompanionEntity companion, ServerLevel level) {
		UUID ownerUuid = companion.ownerUuid();
		if (ownerUuid == null || companion.isDeadOrDying()) {
			return;
		}
		if (!isCurrentGeneration(ownerUuid, companion.getUUID(), companion.generationId())) {
			return;
		}
		syncRuntimeState(companion, level);
	}

	public void updateStance(UUID ownerUuid, CompanionStance stance, Optional<BlockPos> stayAnchor) {
		CompanionRecord existing = records.get(ownerUuid);
		if (existing == null || stance == null) {
			return;
		}
		Optional<BlockPos> resolvedAnchor = stance == CompanionStance.STAY
				? (stayAnchor != null ? stayAnchor : existing.stayAnchor())
				: Optional.empty();
		if (existing.stance() == stance && existing.stayAnchor().equals(resolvedAnchor)) {
			return;
		}
		records.put(ownerUuid, existing.withStance(stance, resolvedAnchor));
		setDirty();
	}

	public Optional<CompanionEntity> findLoadedCompanion(MinecraftServer server, UUID playerUuid) {
		CompanionRecord record = records.get(playerUuid);
		if (record == null || record.isRespawning() || record.isDismissed()) {
			return Optional.empty();
		}
		Entity entity = server.overworld().getEntityInAnyDimension(record.companionUuid());
		if (entity instanceof CompanionEntity companion && !companion.isRemoved() && companion.isAlive()) {
			return Optional.of(companion);
		}
		return Optional.empty();
	}

	private Optional<CompanionEntity> findOrLoadCompanion(MinecraftServer server, CompanionRecord record) {
		Optional<CompanionEntity> loaded = findLoadedCompanion(server, record.playerUuid());
		if (loaded.isPresent() || record.lastPos().isEmpty()) {
			return loaded;
		}
		GlobalPos savedPos = record.lastPos().get();
		ServerLevel savedLevel = server.getLevel(savedPos.dimension());
		if (savedLevel != null) {
			savedLevel.getChunk(savedPos.pos());
			return findLoadedCompanion(server, record.playerUuid());
		}
		return Optional.empty();
	}

	public CompanionEntity onPlayerJoinDelayed(ServerPlayer player) {
		CompanionRecord existing = records.get(player.getUUID());
		if (existing != null && existing.isDismissed()) {
			return null;
		}
		if (existing == null && !SoulMateConfig.current().autoSpawnOnJoin()) {
			return null;
		}
		CompanionEntity companion = ensureCompanionForPlayer(player);
		if (companion != null && !companion.profile().configured()) {
			SoulMateNetworking.sendOpenOnboarding(player, companion);
		}
		return companion;
	}

	public boolean dismissCompanion(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		UUID playerUuid = player.getUUID();
		CompanionRecord existing = records.get(playerUuid);
		if (existing != null && existing.isDismissed()) {
			return false;
		}
		if (existing != null) {
			findOrLoadCompanion(server, existing).ifPresent(companion -> {
				if (companion.level() instanceof ServerLevel sl) {
					syncRuntimeState(companion, sl);
				}
				companion.discard();
			});
			CompanionRecord refreshed = records.get(playerUuid);
			if (refreshed != null) {
				records.put(playerUuid, refreshed.asDismissed());
				setDirty();
			}
			return true;
		}
		CompanionRecord dismissed = new CompanionRecord(
				playerUuid, UUID.randomUUID(), 0, Optional.empty(), CompanionRecord.STATE_DISMISSED, 0L,
				ProfileComponent.DEFAULT_UNCONFIGURED, MindState.DEFAULT, CompanionVitals.DEFAULT,
				CompanionStance.FOLLOW, PersonalityProfile.BALANCED,
				BrainMemoryCodecs.SpatialSnapshot.EMPTY, LongTermMemory.Snapshot.EMPTY, Map.of(),
				CompanionItemsSnapshot.EMPTY, Optional.empty());
		records.put(playerUuid, dismissed);
		setDirty();
		return true;
	}

	public CompanionEntity summonCompanion(ServerPlayer player) {
		UUID playerUuid = player.getUUID();
		CompanionRecord record = records.get(playerUuid);
		if (record != null && record.isDismissed()) {
			CompanionEntity companion = spawnNewGeneration(SpawnSpec.fromRecord(
					player, record, record.generationId() + 1, record.vitals(),
					taskQueues.get(playerUuid), null, null));
			SoulMateNetworking.sendProfileSync(player, companion);
			return companion;
		}
		return ensureCompanionForPlayer(player);
	}

	/**
	 * Resolves an existing alive companion for {@code player} without ever creating a brand-new record
	 * when {@code autoSpawnOnJoin = false} or when the companion is dismissed/respawning.
	 */
	public CompanionEntity resolveExistingCompanion(ServerPlayer player) {
		if (player == null) {
			return null;
		}
		CompanionRecord record = records.get(player.getUUID());
		if (record == null || record.isDismissed() || record.isRespawning()) {
			return null;
		}
		return ensureCompanionForPlayer(player);
	}

	public CompanionEntity ensureCompanionForPlayer(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		UUID playerUuid = player.getUUID();
		CompanionRecord record = records.get(playerUuid);
		if (record != null && record.isDismissed()) {
			return null;
		}
		long gameTime = server.overworld().getGameTime();

		CompanionEntity companion;
		if (record == null) {
			companion = spawnNewGeneration(SpawnSpec.fresh(player));
		} else if (record.isRespawning()) {
			if (gameTime >= record.respawnAtGameTime()) {
				companion = spawnNewGeneration(SpawnSpec.fromRecord(
						player, record, record.generationId() + 1, CompanionVitals.DEFAULT,
						taskQueues.get(playerUuid), null, null));
			} else {
				int remaining = (int) Math.min(Integer.MAX_VALUE, record.respawnAtGameTime() - gameTime);
				scheduleRespawn(playerUuid, remaining);
				return null;
			}
		} else {
			Optional<CompanionEntity> loaded = findOrLoadCompanion(server, record);
			if (loaded.isPresent()) {
				companion = loaded.get();
				companion.applyProfile(record.profile());
			} else {
				ServerLevel stayLevel = null;
				Vec3 stayPos = null;
				if (record.stance() == CompanionStance.STAY && record.lastPos().isPresent()) {
					GlobalPos saved = record.lastPos().get();
					ServerLevel candidateLevel = server.getLevel(saved.dimension());
					if (candidateLevel != null) {
						BlockPos anchorPos = record.stayAnchor().orElse(saved.pos());
						stayLevel = candidateLevel;
						stayPos = new Vec3(anchorPos.getX() + 0.5, anchorPos.getY(), anchorPos.getZ() + 0.5);
					}
				}
				companion = spawnNewGeneration(SpawnSpec.fromRecord(
						player, record, record.generationId() + 1, record.vitals(),
						taskQueues.get(playerUuid), stayLevel, stayPos));
			}
		}

		SoulMateNetworking.sendProfileSync(player, companion);
		return companion;
	}

	public void applyProfileUpdate(ServerPlayer owner, ProfileComponent requested) {
		CompanionEntity companion = resolveExistingCompanion(owner);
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

	public boolean teleportForFollow(ServerPlayer player) {
		if (player == null || player.isFallFlying() || player.isSpectator()) {
			return false;
		}
		MinecraftServer server = player.level().getServer();
		UUID playerUuid = player.getUUID();
		CompanionRecord record = records.get(playerUuid);
		if (record == null || record.isRespawning() || record.isDismissed() || record.stance() == CompanionStance.STAY) {
			return false;
		}
		Optional<Vec3> safeOpt = findSafePosNear(player.level(), player.blockPosition(), 5);
		if (safeOpt.isEmpty()) {
			return false;
		}
		Optional<CompanionEntity> loaded = findOrLoadCompanion(server, record);
		if (loaded.isEmpty()) {
			return false;
		}
		CompanionEntity companion = loaded.get();
		if (companion.stance() == CompanionStance.STAY) {
			return false;
		}
		Vec3 safePos = safeOpt.get();
		ServerLevel targetLevel = player.level();
		if (companion.level() == targetLevel) {
			companion.snapTo(safePos.x, safePos.y, safePos.z, player.getYRot(), 0.0f);
			companion.getNavigation().stop();
		} else {
			companion.teleportTo(
					targetLevel, safePos.x, safePos.y, safePos.z, Set.of(), player.getYRot(), 0.0f, false);
		}
		companion.navigationService().clear();
		updateLastKnownPosition(playerUuid, GlobalPos.of(targetLevel.dimension(), BlockPos.containing(safePos)));
		SoulMateNetworking.broadcastProfileSync(companion);
		return true;
	}

	public CompanionEntity recallCompanion(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		UUID playerUuid = player.getUUID();
		CompanionRecord record = records.get(playerUuid);
		Vec3 safePos = findSafeSpawnPosition(player);

		if (record != null && record.isDismissed()) {
			return null;
		}
		if (record == null) {
			return spawnNewGeneration(SpawnSpec.fresh(player));
		}
		if (record.isRespawning()) {
			long gameTime = server.overworld().getGameTime();
			if (gameTime < record.respawnAtGameTime()) {
				return null;
			}
			Optional<BlockPos> anchor = record.stance() == CompanionStance.STAY
					? Optional.of(BlockPos.containing(safePos)) : Optional.empty();
			return spawnNewGeneration(SpawnSpec.fromRecord(
					player, record.withStance(record.stance(), anchor), record.generationId() + 1,
					CompanionVitals.DEFAULT, taskQueues.get(playerUuid), null, null));
		}

		Optional<CompanionEntity> loaded = findOrLoadCompanion(server, record);
		if (loaded.isPresent()) {
			CompanionEntity companion = loaded.get();
			ServerLevel targetLevel = player.level();
			if (companion.level() == targetLevel) {
				companion.snapTo(safePos.x, safePos.y, safePos.z, player.getYRot(), 0.0f);
			} else {
				companion.teleportTo(
						targetLevel, safePos.x, safePos.y, safePos.z, Set.of(), player.getYRot(), 0.0f, false);
			}
			companion.getNavigation().stop();
			companion.navigationService().clear();
			companion.btRunner().wakeUp();
			if (companion.stance() == CompanionStance.STAY) {
				BlockPos recalledBlock = BlockPos.containing(safePos);
				companion.applyStance(CompanionStance.STAY,
						new BlockPos3i(recalledBlock.getX(), recalledBlock.getY(), recalledBlock.getZ()));
				updateStance(playerUuid, CompanionStance.STAY, Optional.of(recalledBlock));
			}
			updateLastKnownPosition(playerUuid, GlobalPos.of(targetLevel.dimension(), BlockPos.containing(safePos)));
			SoulMateNetworking.broadcastProfileSync(companion);
			return companion;
		}

		Optional<BlockPos> anchor = record.stance() == CompanionStance.STAY
				? Optional.of(BlockPos.containing(safePos)) : Optional.empty();
		return spawnNewGeneration(SpawnSpec.fromRecord(
				player, record.withStance(record.stance(), anchor), record.generationId() + 1,
				record.vitals(), taskQueues.get(playerUuid), null, null));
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
		Optional<BlockPos> stayAnchorSnap = companion.stance() == CompanionStance.STAY
				? companion.stayAnchor().map(a -> new BlockPos(a.x(), a.y(), a.z()))
				: Optional.empty();
		taskQueues.remove(ownerUuid);
		companion.taskQueue().clearAll();
		records.put(ownerUuid, existing
				.withProfile(companion.profile())
				.withMindState(companion.mindState().snapshot())
				.withStance(companion.stance(), stayAnchorSnap)
				.withBrainMemory(
						companion.brain().personality(),
						BrainMemoryCodecs.SpatialSnapshot.from(companion.brain().spatialMemory()),
						companion.brain().longTermMemory().snapshot(),
						companion.brain().memoryStore().encodeAll(true))
				.withItems(CompanionItemsSnapshot.capture(companion))
				.asRespawning(respawnAt));
		setDirty();
		scheduleRespawn(ownerUuid, RESPAWN_COOLDOWN_TICKS);
	}

	public void clearTaskQueue(UUID ownerUuid) {
		if (ownerUuid != null && taskQueues.remove(ownerUuid) != null) {
			setDirty();
		}
	}

	public void onPlayerChangedDimension(ServerPlayer player) {
		UUID playerUuid = player.getUUID();
		CompanionRecord existing = records.get(playerUuid);
		if (existing == null || existing.stance() == CompanionStance.STAY || existing.isDismissed()) {
			return;
		}
		ServerTaskScheduler.schedule(5, server -> {
			ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
			if (current != null && !current.isRemoved()) {
				CompanionRecord latest = records.get(playerUuid);
				if (latest != null && latest.stance() != CompanionStance.STAY && !latest.isDismissed()) {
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

	private record SpawnSpec(
			ServerPlayer player,
			int generationId,
			ProfileComponent profile,
			MindState mindState,
			CompanionVitals vitals,
			CompanionStance stance,
			PersonalityProfile personality,
			BrainMemoryCodecs.SpatialSnapshot spatialMemory,
			LongTermMemory.Snapshot longTermMemory,
			Map<String, String> memoryModules,
			CompanionItemsSnapshot items,
			Optional<BlockPos> stayAnchor,
			TaskQueueComponent.Snapshot taskQueue,
			ServerLevel overrideLevel,
			Vec3 overridePos) {

		static SpawnSpec fresh(ServerPlayer player) {
			return new SpawnSpec(
					player, 1, ProfileComponent.DEFAULT_UNCONFIGURED, MindState.DEFAULT, CompanionVitals.DEFAULT,
					CompanionStance.FOLLOW, PersonalityProfile.BALANCED,
					BrainMemoryCodecs.SpatialSnapshot.EMPTY, LongTermMemory.Snapshot.EMPTY, Map.of(),
					CompanionItemsSnapshot.EMPTY, Optional.empty(), TaskQueueComponent.Snapshot.EMPTY, null, null);
		}

		static SpawnSpec fromRecord(
				ServerPlayer player,
				CompanionRecord record,
				int nextGen,
				CompanionVitals vitals,
				TaskQueueComponent.Snapshot taskQueue,
				ServerLevel overrideLevel,
				Vec3 overridePos) {
			return new SpawnSpec(
					player, nextGen, record.profile(), record.mindState(), vitals,
					record.stance(), record.personality(), record.spatialMemory(),
					record.longTermMemory(), record.memoryModules(),
					record.items(), record.stayAnchor(),
					taskQueue != null ? taskQueue : TaskQueueComponent.Snapshot.EMPTY,
					overrideLevel, overridePos);
		}
	}

	private CompanionEntity spawnNewGeneration(SpawnSpec spec) {
		ServerPlayer player = spec.player();
		int generationId = spec.generationId();
		ServerLevel level = spec.overrideLevel() != null ? spec.overrideLevel() : player.level();
		Vec3 spawnPos = spec.overridePos() != null ? spec.overridePos() : findSafeSpawnPosition(player);
		CompanionStance resolvedStance = spec.stance() != null ? spec.stance() : CompanionStance.FOLLOW;
		PersonalityProfile resolvedPersonality =
				spec.personality() != null ? spec.personality() : PersonalityProfile.BALANCED;
		BrainMemoryCodecs.SpatialSnapshot resolvedSpatial =
				spec.spatialMemory() != null ? spec.spatialMemory() : BrainMemoryCodecs.SpatialSnapshot.EMPTY;
		LongTermMemory.Snapshot resolvedLongTerm =
				spec.longTermMemory() != null ? spec.longTermMemory() : LongTermMemory.Snapshot.EMPTY;
		Map<String, String> resolvedModules =
				spec.memoryModules() != null ? Map.copyOf(spec.memoryModules()) : Map.of();
		CompanionItemsSnapshot resolvedItems =
				spec.items() != null ? spec.items() : CompanionItemsSnapshot.EMPTY;

		CompanionEntity companion = new CompanionEntity(SoulMateEntities.COMPANION, level);
		companion.bindToOwner(player.getUUID(), generationId);
		companion.applyProfile(spec.profile());
		companion.mindState().apply(spec.mindState());
		companion.vitals().apply(spec.vitals());
		companion.brain().setPersonality(resolvedPersonality);
		resolvedSpatial.applyTo(companion.brain().spatialMemory());
		companion.brain().longTermMemory().applySnapshot(resolvedLongTerm);
		companion.brain().loadMemoryModules(resolvedModules);
		resolvedItems.applyTo(companion);
		if (spec.taskQueue() != null) {
			companion.taskQueue().applySnapshot(spec.taskQueue());
		}
		companion.snapTo(spawnPos.x, spawnPos.y, spawnPos.z, player.getYRot(), 0.0f);
		BlockPos spawnBlock = BlockPos.containing(spawnPos);
		Optional<BlockPos> resolvedAnchor = resolvedStance == CompanionStance.STAY
				? Optional.of(spec.stayAnchor() != null && spec.stayAnchor().isPresent()
						? spec.stayAnchor().get() : spawnBlock)
				: Optional.empty();
		companion.applyStance(
				resolvedStance,
				resolvedAnchor.map(a -> new BlockPos3i(a.getX(), a.getY(), a.getZ())).orElse(null));

		CompanionRecord record = new CompanionRecord(
				player.getUUID(),
				companion.getUUID(),
				generationId,
				Optional.of(GlobalPos.of(level.dimension(), spawnBlock)),
				CompanionRecord.STATE_ALIVE,
				0L,
				spec.profile(),
				spec.mindState(),
				spec.vitals(),
				resolvedStance,
				resolvedPersonality,
				resolvedSpatial,
				resolvedLongTerm,
				resolvedModules,
				resolvedItems,
				resolvedAnchor);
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
		return findSafePosNear(player.level(), player.blockPosition(), 5).orElseGet(player::position);
	}

	public static Optional<Vec3> findSafePosNear(ServerLevel level, BlockPos base, int maxRadius) {
		int clamped = Math.max(1, Math.min(10, maxRadius));
		for (int ring = 1; ring <= clamped; ring++) {
			for (int dx = -ring; dx <= ring; dx++) {
				for (int dz = -ring; dz <= ring; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
						continue;
					}
					for (int dy = 2; dy >= -3; dy--) {
						BlockPos feet = base.offset(dx, dy, dz);
						if (TerrainSafetyHelper.isSafeStandingCell(level, feet)) {
							return Optional.of(new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5));
						}
					}
				}
			}
		}
		// Check center column itself if safe
		for (int dy = 2; dy >= -3; dy--) {
			BlockPos feet = base.offset(0, dy, 0);
			if (TerrainSafetyHelper.isSafeStandingCell(level, feet)) {
				return Optional.of(new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5));
			}
		}
		return Optional.empty();
	}
}
