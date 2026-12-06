package com.soulmate.core.skin;

import com.soulmate.SoulMateMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * World-scoped content-addressed storage for validated custom companion skins ({@code <world>/soulmate/skins/<sha256>.png}).
 */
public final class ServerSkinStorage {
	private ServerSkinStorage() {
	}

	public static Path skinsDir(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("soulmate").resolve("skins");
	}

	public static SkinValidator.ValidatedSkin saveValidated(MinecraftServer server, byte[] rawBytes) {
		SkinValidator.ValidatedSkin validated = SkinValidator.validateAndNormalize(
				rawBytes, SkinValidator.MAX_NETWORK_BYTES);
		Path dir = skinsDir(server);
		Path target = dir.resolve(validated.sha256Hex() + ".png");
		try {
			Files.createDirectories(dir);
			if (!Files.exists(target)) {
				Files.write(target, validated.pngBytes());
			}
		} catch (IOException e) {
			SoulMateMod.LOGGER.error("Failed to save companion skin {}: {}", validated.sha256Hex(), e.getMessage());
		}
		return validated;
	}

	public static Optional<byte[]> load(MinecraftServer server, String sha256Hex) {
		if (!SkinValidator.isValidSha256Hex(sha256Hex)) {
			return Optional.empty();
		}
		Path file = skinsDir(server).resolve(sha256Hex + ".png");
		if (!Files.isRegularFile(file)) {
			return Optional.empty();
		}
		try {
			byte[] bytes = Files.readAllBytes(file);
			if (bytes.length > SkinValidator.MAX_NETWORK_BYTES) {
				return Optional.empty();
			}
			return Optional.of(bytes);
		} catch (IOException e) {
			SoulMateMod.LOGGER.warn("Failed to read saved skin {}: {}", sha256Hex, e.getMessage());
			return Optional.empty();
		}
	}
}
