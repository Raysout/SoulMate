package com.soulmate.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.api.mind.MindState;
import com.soulmate.core.component.MindStateComponent;
import com.soulmate.core.component.ProfileComponent;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;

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
		MindState mindState) {

	public static final String STATE_ALIVE = "ALIVE";
	public static final String STATE_RESPAWNING = "RESPAWNING";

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
					.forGetter(CompanionRecord::mindState)
	).apply(instance, CompanionRecord::new));

	public boolean isRespawning() {
		return STATE_RESPAWNING.equals(state);
	}

	public CompanionRecord withLastPos(GlobalPos pos) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, Optional.of(pos), state, respawnAtGameTime, profile, mindState);
	}

	public CompanionRecord withProfile(ProfileComponent updatedProfile) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, lastPos, state, respawnAtGameTime, updatedProfile, mindState);
	}

	public CompanionRecord withMindState(MindState updatedMind) {
		return new CompanionRecord(
				playerUuid, companionUuid, generationId, lastPos, state, respawnAtGameTime, profile, updatedMind);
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
				mindState);
	}
}
