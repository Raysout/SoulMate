package com.soulmate.client.skin;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.soulmate.SoulMateMod;
import com.soulmate.api.appearance.SkinRef;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.skin.SkinValidator;
import com.soulmate.network.RequestSkinC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Asynchronous client-side skin manager.
 * Resolves built-in presets, server-synced SHA-256 PNG files, and Minecraft username skins off-thread,
 * registering {@link DynamicTexture} strictly on the render thread via {@code Minecraft.getInstance().execute(...)}.
 */
public final class AsyncSkinManager {
	public static final Identifier STEVE_SKIN =
			Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png");
	public static final Identifier ALEX_SKIN =
			Identifier.withDefaultNamespace("textures/entity/player/slim/alex.png");
	public static final Identifier ARIA_SKIN =
			Identifier.withDefaultNamespace("textures/entity/player/slim/ari.png");
	public static final Identifier KAI_SKIN =
			Identifier.withDefaultNamespace("textures/entity/player/wide/kai.png");

	public static final List<String> PRESET_NAMES = List.of("steve", "alex", "ari", "kai");

	private static final Map<String, Identifier> PRESET_MAP = Map.of(
			"steve", STEVE_SKIN,
			"alex", ALEX_SKIN,
			"ari", ARIA_SKIN,
			"kai", KAI_SKIN
	);

	private static final ExecutorService IO_EXECUTOR = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "SoulMate-SkinLoader");
		t.setDaemon(true);
		return t;
	});

	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(4))
			.build();

	private static final Map<String, Identifier> LOADED_TEXTURES = new ConcurrentHashMap<>();
	private static final Set<String> IN_FLIGHT_REQUESTS = ConcurrentHashMap.newKeySet();

	private AsyncSkinManager() {
	}

	public static Identifier resolveTexture(SkinRef ref) {
		if (ref == null) {
			return STEVE_SKIN;
		}
		if (ProfileComponent.SKIN_SOURCE_PRESET.equals(ref.sourceId())) {
			return PRESET_MAP.getOrDefault(ref.value().toLowerCase(Locale.ROOT), STEVE_SKIN);
		}
		if (ProfileComponent.SKIN_SOURCE_FILE.equals(ref.sourceId())) {
			String sha = ref.value().toLowerCase(Locale.ROOT);
			if (!SkinValidator.isValidSha256Hex(sha)) {
				return fallbackForModel(ref);
			}
			Identifier cached = LOADED_TEXTURES.get("file:" + sha);
			if (cached != null) {
				return cached;
			}
			if (IN_FLIGHT_REQUESTS.add("file:" + sha)
					&& ClientPlayNetworking.canSend(RequestSkinC2SPayload.TYPE)) {
				ClientPlayNetworking.send(new RequestSkinC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, sha));
			}
			return fallbackForModel(ref);
		}
		if (ProfileComponent.SKIN_SOURCE_PLAYER.equals(ref.sourceId())) {
			String username = ref.value().trim();
			if (username.isEmpty() || username.length() > 16) {
				return fallbackForModel(ref);
			}
			String key = "player:" + username.toLowerCase(Locale.ROOT);
			Identifier cached = LOADED_TEXTURES.get(key);
			if (cached != null) {
				return cached;
			}
			if (IN_FLIGHT_REQUESTS.add(key)) {
				fetchPlayerSkinAsync(username, key);
			}
			return fallbackForModel(ref);
		}
		return fallbackForModel(ref);
	}

	public static void onSkinDataReceived(String sha256Hex, byte[] pngBytes) {
		if (!SkinValidator.isValidSha256Hex(sha256Hex) || pngBytes == null || pngBytes.length == 0) {
			return;
		}
		String cacheKey = "file:" + sha256Hex;
		IO_EXECUTOR.execute(() -> registerPngBytes(cacheKey, SoulMateMod.id("dynamic_skin/file_" + sha256Hex), pngBytes));
	}

	public static void loadLocalFileAsync(
			Path path,
			Consumer<SkinValidator.ValidatedSkin> onSuccess,
			Consumer<String> onError) {
		IO_EXECUTOR.execute(() -> {
			try {
				if (!Files.isRegularFile(path)) {
					Minecraft.getInstance().execute(() -> onError.accept("File not found: " + path));
					return;
				}
				byte[] rawBytes = Files.readAllBytes(path);
				SkinValidator.ValidatedSkin validated = SkinValidator.validateAndNormalize(
						rawBytes, SkinValidator.MAX_DISK_BYTES);
				Minecraft.getInstance().execute(() -> onSuccess.accept(validated));
			} catch (Exception e) {
				String msg = e.getMessage() != null ? e.getMessage() : "Failed to load skin PNG";
				Minecraft.getInstance().execute(() -> onError.accept(msg));
			}
		});
	}

	private static void fetchPlayerSkinAsync(String username, String cacheKey) {
		IO_EXECUTOR.execute(() -> {
			try {
				String safeUser = username.replaceAll("[^A-Za-z0-9_]", "");
				if (safeUser.isEmpty()) {
					return;
				}
				HttpRequest profileReq = HttpRequest.newBuilder(
								URI.create("https://api.mojang.com/users/profiles/minecraft/" + safeUser))
						.timeout(Duration.ofSeconds(5))
						.GET()
						.build();
				HttpResponse<String> profileResp = HTTP.send(profileReq, HttpResponse.BodyHandlers.ofString());
				if (profileResp.statusCode() != 200) {
					return;
				}
				String uuid = JsonParser.parseString(profileResp.body()).getAsJsonObject().get("id").getAsString();

				HttpRequest sessionReq = HttpRequest.newBuilder(
								URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid))
						.timeout(Duration.ofSeconds(5))
						.GET()
						.build();
				HttpResponse<String> sessionResp = HTTP.send(sessionReq, HttpResponse.BodyHandlers.ofString());
				if (sessionResp.statusCode() != 200) {
					return;
				}
				JsonArray props = JsonParser.parseString(sessionResp.body()).getAsJsonObject().getAsJsonArray("properties");
				if (props == null || props.isEmpty()) {
					return;
				}
				String b64 = props.get(0).getAsJsonObject().get("value").getAsString();
				String decoded = new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8);
				JsonObject textures = JsonParser.parseString(decoded).getAsJsonObject().getAsJsonObject("textures");
				if (textures == null || !textures.has("SKIN")) {
					return;
				}
				String skinUrl = textures.getAsJsonObject("SKIN").get("url").getAsString();

				HttpRequest imgReq = HttpRequest.newBuilder(URI.create(skinUrl))
						.timeout(Duration.ofSeconds(5))
						.GET()
						.build();
				HttpResponse<byte[]> imgResp = HTTP.send(imgReq, HttpResponse.BodyHandlers.ofByteArray());
				if (imgResp.statusCode() != 200) {
					return;
				}
				SkinValidator.ValidatedSkin validated = SkinValidator.validateAndNormalize(
						imgResp.body(), SkinValidator.MAX_DISK_BYTES);
				Identifier texId = SoulMateMod.id("dynamic_skin/player_" + safeUser.toLowerCase(Locale.ROOT));
				registerPngBytes(cacheKey, texId, validated.pngBytes());
			} catch (Exception e) {
				SoulMateMod.LOGGER.debug("Player skin lookup failed for '{}': {}", username, e.getMessage());
			}
		});
	}

	private static void registerPngBytes(String cacheKey, Identifier textureId, byte[] pngBytes) {
		try {
			SkinValidator.ValidatedSkin validated = SkinValidator.validateAndNormalize(
					pngBytes, SkinValidator.MAX_NETWORK_BYTES);
			NativeImage image = NativeImage.read(validated.pngBytes());
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				DynamicTexture texture = new DynamicTexture(() -> textureId.toString(), image);
				mc.getTextureManager().register(textureId, texture);
				LOADED_TEXTURES.put(cacheKey, textureId);
				SoulMateMod.LOGGER.info("Registered client DynamicTexture {} for {}", textureId, cacheKey);
			});
		} catch (Exception e) {
			SoulMateMod.LOGGER.warn("Failed to decode companion skin {}: {}", cacheKey, e.getMessage());
		}
	}

	private static Identifier fallbackForModel(SkinRef ref) {
		return ref.modelType().isSlim() ? ALEX_SKIN : STEVE_SKIN;
	}

	public static void clearSessionCache() {
		Minecraft mc = Minecraft.getInstance();
		for (Identifier texId : LOADED_TEXTURES.values()) {
			mc.execute(() -> mc.getTextureManager().release(texId));
		}
		LOADED_TEXTURES.clear();
		IN_FLIGHT_REQUESTS.clear();
	}

	public static void shutdown() {
		IO_EXECUTOR.shutdownNow();
	}
}
