package com.soulmate.core.audio;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.appearance.VoicePack;
import com.soulmate.registry.VoicePackRegistry;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovers user-added custom mono OGG voice packs from {@code config/soulmate/voices/<pack_id>/}.
 * Each subfolder may contain {@code greeting.ogg}, {@code agree.ogg}, {@code task_done.ogg},
 * {@code decline.ogg}, {@code hurt.ogg} (mono OGG Vorbis) plus an optional {@code pack.json}:
 * {@code {"displayName": "My Voice", "gender": "soulmate:female"}}.
 */
public final class CustomVoicePackLoader {
	public static final String CUSTOM_PREFIX = "custom_voice/";
	private static final Map<Identifier, Path> RESOLVED_PACK_DIRS = new ConcurrentHashMap<>();
	private static final String README_TEXT = """
			SoulMate Custom Voice Packs
			===========================
			To add your own voice pack:
			1. Create a folder here with a lowercase name, e.g.: my_voice
			2. Place mono OGG Vorbis (.ogg) audio files inside:
			   - greeting.ogg
			   - agree.ogg
			   - task_done.ogg
			   - decline.ogg
			   - hurt.ogg
			3. (Optional) Add pack.json:
			   {
			     "displayName": "My Voice",
			     "gender": "soulmate:female"
			   }
			4. Click "Reload Voices" in the SoulMate setup screen (or restart the game).
			Note: Minecraft 3D positional audio requires MONO (1 channel) OGG files.
			""";

	private CustomVoicePackLoader() {
	}

	public static int scanAndRegister(Path voicesRootDir, VoicePackRegistry registry) {
		ensureDirectoryAndReadme(voicesRootDir);
		registry.clearUserCustomPacks();
		RESOLVED_PACK_DIRS.clear();

		int loaded = 0;
		try (DirectoryStream<Path> dirs = Files.newDirectoryStream(voicesRootDir, Files::isDirectory)) {
			for (Path packDir : dirs) {
				Optional<VoicePack> pack = loadPackFromDir(packDir);
				if (pack.isPresent()) {
					registry.registerOrReplace(pack.get());
					RESOLVED_PACK_DIRS.put(pack.get().id(), packDir.toAbsolutePath().normalize());
					loaded++;
				}
			}
		} catch (IOException e) {
			SoulMateMod.LOGGER.warn("Failed to scan custom voice packs in {}: {}", voicesRootDir, e.getMessage());
		}
		if (loaded > 0) {
			SoulMateMod.LOGGER.info("Loaded {} custom SoulMate voice pack(s) from {}", loaded, voicesRootDir);
		}
		return loaded;
	}

	public static Optional<Path> resolveCustomOggFile(Path voicesRootDir, Identifier voicePackId, VoiceEvent event) {
		String path = voicePackId.getPath();
		if (!SoulMateMod.MOD_ID.equals(voicePackId.getNamespace()) || !path.startsWith(CUSTOM_PREFIX)) {
			return Optional.empty();
		}
		Path normalizedRoot = voicesRootDir.toAbsolutePath().normalize();
		Path packDir = RESOLVED_PACK_DIRS.get(voicePackId);
		if (packDir == null || !packDir.startsWith(normalizedRoot) || !Files.isDirectory(packDir)) {
			String folderName = sanitizeFolderId(path.substring(CUSTOM_PREFIX.length()));
			if (folderName.isEmpty()) {
				return Optional.empty();
			}
			packDir = normalizedRoot.resolve(folderName).normalize();
			if (!packDir.startsWith(normalizedRoot)) {
				return Optional.empty();
			}
		}
		Path exact = packDir.resolve(event.key() + ".ogg");
		if (Files.isRegularFile(exact)) {
			return Optional.of(exact);
		}
		Path fallback = packDir.resolve(VoiceEvent.GREETING.key() + ".ogg");
		return Files.isRegularFile(fallback) ? Optional.of(fallback) : Optional.empty();
	}

	private static Optional<VoicePack> loadPackFromDir(Path packDir) {
		String rawName = packDir.getFileName().toString();
		String safeId = sanitizeFolderId(rawName);
		if (safeId.isEmpty()) {
			return Optional.empty();
		}

		Map<VoiceEvent, Identifier> eventMap = new EnumMap<>(VoiceEvent.class);
		for (VoiceEvent event : VoiceEvent.values()) {
			Path oggFile = packDir.resolve(event.key() + ".ogg");
			if (Files.isRegularFile(oggFile)) {
				eventMap.put(event, SoulMateMod.id(CUSTOM_PREFIX + safeId + "/" + event.key()));
			}
		}
		if (eventMap.isEmpty()) {
			return Optional.empty();
		}

		String displayName = rawName + " (Custom)";
		Identifier defaultGenderId = SoulMateMod.id("male");

		Path metaFile = packDir.resolve("pack.json");
		if (Files.isRegularFile(metaFile)) {
			try {
				JsonObject obj = JsonParser.parseString(Files.readString(metaFile, StandardCharsets.UTF_8))
						.getAsJsonObject();
				if (obj.has("displayName") && obj.get("displayName").isJsonPrimitive()) {
					String customName = obj.get("displayName").getAsString().trim();
					if (!customName.isEmpty()) {
						displayName = customName;
					}
				}
				if (obj.has("gender") && obj.get("gender").isJsonPrimitive()) {
					Identifier parsed = Identifier.tryParse(obj.get("gender").getAsString().trim());
					if (parsed != null) {
						defaultGenderId = parsed;
					}
				}
			} catch (Exception e) {
				SoulMateMod.LOGGER.warn("Ignoring malformed pack.json in {}: {}", packDir, e.getMessage());
			}
		}

		Identifier packId = SoulMateMod.id(CUSTOM_PREFIX + safeId);
		return Optional.of(new VoicePack(packId, displayName, defaultGenderId, eventMap, true));
	}

	private static void ensureDirectoryAndReadme(Path voicesRootDir) {
		try {
			Files.createDirectories(voicesRootDir);
			Path readme = voicesRootDir.resolve("README.txt");
			if (!Files.exists(readme)) {
				Files.writeString(readme, README_TEXT, StandardCharsets.UTF_8);
			}
		} catch (IOException e) {
			SoulMateMod.LOGGER.warn("Could not initialize custom voices directory {}: {}", voicesRootDir, e.getMessage());
		}
	}

	public static String sanitizeFolderId(String raw) {
		if (raw == null) {
			return "";
		}
		String lower = raw.toLowerCase(Locale.ROOT);
		StringBuilder sb = new StringBuilder(lower.length());
		for (int i = 0; i < lower.length(); i++) {
			char c = lower.charAt(i);
			if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
				sb.append(c);
			}
		}
		return sb.toString();
	}
}
