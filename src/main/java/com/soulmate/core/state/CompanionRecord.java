package com.soulmate.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.ai.mind.LongTermMemory;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.core.component.BrainMemoryCodecs;
import com.soulmate.core.component.MindStateComponent;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.component.VitalsComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public record CompanionRecord(
		UUID playerUuid,
		UUID companionUuid,
		int generationId,
		Optional<GlobalPos> lastPos,
		String state,
		long respawnAtGameTime,
		ProfileComponent profile,
		MindState mindState,
		CompanionVitals vitals,
		CompanionStance stance,
		PersonalityProfile personality,
		BrainMemoryCodecs.SpatialSnapshot spatialMemory,
		LongTermMemory.Snapshot longTermMemory,
		Map<String, String> memoryModules,
		CompanionItemsSnapshot items,
		Optional<BlockPos> stayAnchor) {

	public static final String STATE_ALIVE = "ALIVE";
	public static final String STATE_RESPAWNING = "RESPAWNING";
	public static final String STATE_DISMISSED = "DISMISSED";

	public static final Codec<CompanionRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			UUIDUtil.STRING_CODEC.fieldOf("player_uuid").forGetter(CompanionRecord::playerUuid),
			UUIDUtil.STRING_CODEC.fieldOf("companion_uuid").forGetter(CompanionRecord::companionUuid),
			Codec.INT.fieldOf("generation_id").forGetter(CompanionRecord::generationId),
			GlobalPos.CODEC.optionalFieldOf("last_pos").forGetter(CompanionRecord::lastPos),
			Codec.STRING.fieldOf("state").forGetter(CompanionRecord::state),
			Codec.LONG.fieldOf("respawn_at_game_time").forGetter(CompanionRecord::respawnAtGameTime),
			ProfileComponent.CODEC.optionalFieldOf("profile", ProfileComponent.DEFAULT_UNCONFIGURED)
					.forGetter(CompanionRecord::profile),
			MindStateComponent.CODEC.optionalFieldOf("mind_state", MindState.DEFAULT)
					.forGetter(CompanionRecord::mindState),
			VitalsComponent.CODEC.optionalFieldOf("vitals", CompanionVitals.DEFAULT)
					.forGetter(CompanionRecord::vitals),
			CompanionStance.CODEC.optionalFieldOf("stance", CompanionStance.FOLLOW)
					.forGetter(CompanionRecord::stance),
			BrainMemoryCodecs.PERSONALITY_CODEC.optionalFieldOf("personality", PersonalityProfile.BALANCED)
					.forGetter(CompanionRecord::personality),
			BrainMemoryCodecs.SPATIAL_SNAPSHOT_CODEC.optionalFieldOf("spatial_memory", BrainMemoryCodecs.SpatialSnapshot.EMPTY)
					.forGetter(CompanionRecord::spatialMemory),
			BrainMemoryCodecs.LONG_TERM_MEMORY_CODEC.optionalFieldOf("long_term_memory", LongTermMemory.Snapshot.EMPTY)
					.forGetter(CompanionRecord::longTermMemory),
			BrainMemoryCodecs.MODULE_DATA_CODEC.optionalFieldOf("memory_modules", Map.of())
					.forGetter(CompanionRecord::memoryModules),
			CompanionItemsSnapshot.CODEC.optionalFieldOf("items", CompanionItemsSnapshot.EMPTY)
					.forGetter(CompanionRecord::items),
			BlockPos.CODEC.optionalFieldOf("stay_anchor").forGetter(CompanionRecord::stayAnchor)
	).apply(instance, CompanionRecord::new));

	public boolean isRespawning() {
		return STATE_RESPAWNING.equals(state);
	}

	public boolean isDismissed() {
		return STATE_DISMISSED.equals(state);
	}

	public CompanionRecord withLastPos(GlobalPos pos) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, Optional.of(pos), state, respawnAtGameTime,
				profile, mindState, vitals, stance, personality, spatialMemory, longTermMemory, memoryModules,
				items, stayAnchor);
	}

	public CompanionRecord withProfile(ProfileComponent updatedProfile) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, lastPos, state, respawnAtGameTime,
				updatedProfile, mindState, vitals, stance, personality, spatialMemory, longTermMemory, memoryModules,
				items, stayAnchor);
	}

	public CompanionRecord withMindState(MindState updatedMind) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, lastPos, state, respawnAtGameTime,
				profile, updatedMind, vitals, stance, personality, spatialMemory, longTermMemory, memoryModules,
				items, stayAnchor);
	}

	public CompanionRecord withVitals(CompanionVitals updatedVitals) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, lastPos, state, respawnAtGameTime,
				profile, mindState, updatedVitals, stance, personality, spatialMemory, longTermMemory, memoryModules,
				items, stayAnchor);
	}

	public CompanionRecord withStance(CompanionStance updatedStance, Optional<BlockPos> updatedStayAnchor) {
		CompanionStance safeStance = updatedStance != null ? updatedStance : CompanionStance.FOLLOW;
		Optional<BlockPos> safeAnchor = safeStance == CompanionStance.STAY
				? (updatedStayAnchor != null ? updatedStayAnchor : Optional.empty())
				: Optional.empty();
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, lastPos, state, respawnAtGameTime,
				profile, mindState, vitals, safeStance,
				personality, spatialMemory, longTermMemory, memoryModules, items, safeAnchor);
	}

	public CompanionRecord withItems(CompanionItemsSnapshot updatedItems) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, lastPos, state, respawnAtGameTime,
				profile, mindState, vitals, stance, personality, spatialMemory, longTermMemory, memoryModules,
				updatedItems != null ? updatedItems : CompanionItemsSnapshot.EMPTY, stayAnchor);
	}

	public CompanionRecord withBrainMemory(
			PersonalityProfile updatedPersonality,
			BrainMemoryCodecs.SpatialSnapshot updatedSpatial,
			LongTermMemory.Snapshot updatedLongTerm,
			Map<String, String> updatedModules) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, lastPos, state, respawnAtGameTime,
				profile, mindState, vitals, stance,
				updatedPersonality != null ? updatedPersonality : PersonalityProfile.BALANCED,
				updatedSpatial != null ? updatedSpatial : BrainMemoryCodecs.SpatialSnapshot.EMPTY,
				updatedLongTerm != null ? updatedLongTerm : LongTermMemory.Snapshot.EMPTY,
				updatedModules != null ? Map.copyOf(updatedModules) : Map.of(),
				items, stayAnchor);
	}

	public CompanionRecord asRespawning(long respawnAtGameTime) {
		return new CompanionRecord(
				playerUuid,
				companionUuid,
				generationId,
				lastPos,
				STATE_RESPAWNING,
				respawnAtGameTime,
				profile,
				mindState,
				CompanionVitals.DEFAULT,
				stance,
				personality,
				spatialMemory,
				longTermMemory,
				memoryModules,
				items,
				stayAnchor);
	}

	public CompanionRecord asDismissed() {
		return new CompanionRecord(
				playerUuid,
				companionUuid,
				generationId,
				lastPos,
				STATE_DISMISSED,
				0L,
				profile,
				mindState,
				vitals,
				stance,
				personality,
				spatialMemory,
				longTermMemory,
				memoryModules,
				items,
				stayAnchor);
	}
}
