package com.soulmate.compat.gender;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.soulmate.SoulMateMod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Validated companion appearance & physics parameters synced into Wildfire's Female Gender Mod
 * when the optional compatibility bridge is active. Value bounds match {@code com.wildfire.common.entities.Breasts}.
 */
public record FemaleGenderCompatConfig(
		float bustSize,
		float xOffset,
		float yOffset,
		float zOffset,
		float cleavage,
		boolean physicsEnabled,
		boolean uniboob,
		float bounceMultiplier,
		float floppiness,
		boolean showInArmor) {

	public static final float MIN_BUST_SIZE = 0.0f;
	public static final float MAX_BUST_SIZE = 0.8f;
	public static final float MIN_OFFSET_XY = -1.0f;
	public static final float MAX_OFFSET_XY = 1.0f;
	public static final float MIN_OFFSET_Z = -1.0f;
	public static final float MAX_OFFSET_Z = 0.0f;
	public static final float MIN_CLEAVAGE = 0.0f;
	public static final float MAX_CLEAVAGE = 0.1f;
	public static final float MIN_BOUNCE = 0.0f;
	public static final float MAX_BOUNCE = 0.5f;
	public static final float MIN_FLOPPINESS = 0.25f;
	public static final float MAX_FLOPPINESS = 1.0f;

	private static final float DEFAULT_BUST_SIZE = 0.6f;
	private static final float DEFAULT_OFFSET = 0.0f;
	private static final float DEFAULT_CLEAVAGE = 0.0f;
	private static final float DEFAULT_BOUNCE = 0.333f;
	private static final float DEFAULT_FLOPPINESS = 0.75f;

	public static final FemaleGenderCompatConfig DEFAULT = new FemaleGenderCompatConfig(
			DEFAULT_BUST_SIZE,
			DEFAULT_OFFSET,
			DEFAULT_OFFSET,
			DEFAULT_OFFSET,
			DEFAULT_CLEAVAGE,
			true,
			true,
			DEFAULT_BOUNCE,
			DEFAULT_FLOPPINESS,
			true);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public FemaleGenderCompatConfig {
		bustSize = clamp(bustSize, MIN_BUST_SIZE, MAX_BUST_SIZE, DEFAULT_BUST_SIZE);
		xOffset = clamp(xOffset, MIN_OFFSET_XY, MAX_OFFSET_XY, DEFAULT_OFFSET);
		yOffset = clamp(yOffset, MIN_OFFSET_XY, MAX_OFFSET_XY, DEFAULT_OFFSET);
		zOffset = clamp(zOffset, MIN_OFFSET_Z, MAX_OFFSET_Z, DEFAULT_OFFSET);
		cleavage = clamp(cleavage, MIN_CLEAVAGE, MAX_CLEAVAGE, DEFAULT_CLEAVAGE);
		bounceMultiplier = clamp(bounceMultiplier, MIN_BOUNCE, MAX_BOUNCE, DEFAULT_BOUNCE);
		floppiness = clamp(floppiness, MIN_FLOPPINESS, MAX_FLOPPINESS, DEFAULT_FLOPPINESS);
	}

	private static float clamp(float value, float min, float max, float fallback) {
		if (!Float.isFinite(value)) {
			return fallback;
		}
		return Math.max(min, Math.min(max, value));
	}

	public static Path defaultPath() {
		return Path.of("config", SoulMateMod.MOD_ID, "female_gender_compat.json");
	}

	public static FemaleGenderCompatConfig load(Path path) {
		if (path == null || !Files.isRegularFile(path)) {
			return DEFAULT;
		}
		try {
			String json = Files.readString(path, StandardCharsets.UTF_8);
			StoredDto dto = GSON.fromJson(json, StoredDto.class);
			if (dto == null) {
				return DEFAULT;
			}
			return new FemaleGenderCompatConfig(
					dto.bustSize != null ? dto.bustSize : DEFAULT.bustSize,
					dto.xOffset != null ? dto.xOffset : DEFAULT.xOffset,
					dto.yOffset != null ? dto.yOffset : DEFAULT.yOffset,
					dto.zOffset != null ? dto.zOffset : DEFAULT.zOffset,
					dto.cleavage != null ? dto.cleavage : DEFAULT.cleavage,
					dto.physicsEnabled != null ? dto.physicsEnabled : DEFAULT.physicsEnabled,
					dto.uniboob != null ? dto.uniboob : DEFAULT.uniboob,
					dto.bounceMultiplier != null ? dto.bounceMultiplier : DEFAULT.bounceMultiplier,
					dto.floppiness != null ? dto.floppiness : DEFAULT.floppiness,
					dto.showInArmor != null ? dto.showInArmor : DEFAULT.showInArmor);
		} catch (Exception e) {
			SoulMateMod.LOGGER.warn("Failed to read {}, using default Female Gender Mod compat settings: {}", path, e.getMessage());
			return DEFAULT;
		}
	}

	public static void save(Path path, FemaleGenderCompatConfig config) {
		if (path == null || config == null) {
			return;
		}
		try {
			Path parent = path.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(path, GSON.toJson(config), StandardCharsets.UTF_8);
		} catch (IOException e) {
			SoulMateMod.LOGGER.warn("Failed to save {}: {}", path, e.getMessage());
		}
	}

	private static final class StoredDto {
		Float bustSize;
		Float xOffset;
		Float yOffset;
		Float zOffset;
		Float cleavage;
		Boolean physicsEnabled;
		Boolean uniboob;
		Float bounceMultiplier;
		Float floppiness;
		Boolean showInArmor;
	}
}
