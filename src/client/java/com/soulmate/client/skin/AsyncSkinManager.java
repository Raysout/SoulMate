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
import java.util.concurrent.atomic.AtomicLong;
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

	private static final long FAILURE_BACKOFF_NANOS = 30_000_000_000L;
	private static final long IN_FLIGHT_TIMEOUT_NANOS = 10_000_000_000L;
	private static final String ALLOWED_SKIN_HOST = "textures.minecraft.net";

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
	private static final Map<String, Long> IN_FLIGHT_DEADLINES = new ConcurrentHashMap<>();
	private static final Map<String, Long> FAILED_UNTIL_NANOS = new ConcurrentHashMap<>();
	private static final AtomicLong SESSION_EPOCH = new AtomicLong(0L);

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
			String key = "file:" + sha;
			Identifier cached = LOADED_TEXTURES.get(key);
			if (cached != null) {
				return cached;
			}
			if (!isBackedOff(key) && tryStartInFlight(key)) {
				if (ClientPlayNetworking.canSend(RequestSkinC2SPayload.TYPE)) {
					ClientPlayNetworking.send(new RequestSkinC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, sha));
				} else {
					IN_FLIGHT_DEADLINES.remove(key);
				}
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
			if (!isBackedOff(key) && tryStartInFlight(key)) {
				long epoch = SESSION_EPOCH.get();
				fetchPlayerSkinAsync(username, key, epoch);
			}
			return fallbackForModel(ref);
		}
		return fallbackForModel(ref);
	}

	public static void onSkinDataReceived(String sha256Hex, byte[] pngBytes) {
		if (!SkinValidator.isValidSha256Hex(sha256Hex) || pngBytes == null || pngBytes.length == 0) {
			return;
		}
		String cacheKey = "file:" + sha256Hex.toLowerCase(Locale.ROOT);
		FAILED_UNTIL_NANOS.remove(cacheKey);
		long epoch = SESSION_EPOCH.get();
		IO_EXECUTOR.execute(() -> {
			try {
				registerPngBytes(cacheKey, SoulMateMod.id("dynamic_skin/file_" + sha256Hex), pngBytes, epoch);
			} finally {
				IN_FLIGHT_DEADLINES.remove(cacheKey);
			}
		});
	}

	public static void onSkinRequestStatus(String sha256Hex, String status) {
		if (sha256Hex != null && !sha256Hex.isBlank()) {
			String cacheKey = "file:" + sha256Hex.toLowerCase(Locale.ROOT);
			IN_FLIGHT_DEADLINES.remove(cacheKey);
			FAILED_UNTIL_NANOS.put(cacheKey, System.nanoTime() + FAILURE_BACKOFF_NANOS);
		}
		SoulMateMod.LOGGER.debug("Server skin request status for '{}': {}", sha256Hex, status);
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
				long fileSize = Files.size(path);
				if (fileSize > SkinValidator.MAX_DISK_BYTES) {
					Minecraft.getInstance().execute(() -> onError.accept(
							"Skin file exceeds size limit (" + fileSize + " > " + SkinValidator.MAX_DISK_BYTES + " bytes)."));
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

	private static void fetchPlayerSkinAsync(String username, String cacheKey, long epoch) {
		IO_EXECUTOR.execute(() -> {
			boolean succeeded = false;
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
				URI safeSkinUri = sanitizeTrustedSkinUri(textures.getAsJsonObject("SKIN").get("url").getAsString());
				if (safeSkinUri == null) {
					SoulMateMod.LOGGER.warn("Rejected untrusted skin URL for player '{}'", username);
					return;
				}

				HttpRequest imgReq = HttpRequest.newBuilder(safeSkinUri)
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
				succeeded = registerPngBytes(cacheKey, texId, validated.pngBytes(), epoch);
			} catch (Exception e) {
				SoulMateMod.LOGGER.debug("Player skin lookup failed for '{}': {}", username, e.getMessage());
			} finally {
				if (!succeeded) {
					FAILED_UNTIL_NANOS.put(cacheKey, System.nanoTime() + FAILURE_BACKOFF_NANOS);
				}
				IN_FLIGHT_DEADLINES.remove(cacheKey);
			}
		});
	}

	private static URI sanitizeTrustedSkinUri(String rawUrl) {
		if (rawUrl == null || rawUrl.isBlank()) {
			return null;
		}
		try {
			URI parsed = URI.create(rawUrl.trim());
			String scheme = parsed.getScheme();
			String host = parsed.getHost();
			if (host == null || !ALLOWED_SKIN_HOST.equalsIgnoreCase(host)) {
				return null;
			}
			if ("https".equalsIgnoreCase(scheme)) {
				return parsed;
			}
			if ("http".equalsIgnoreCase(scheme)) {
				// Mojang sessionserver JSON frequently returns http://textures.minecraft.net/... — upgrade to HTTPS
				return new URI("https", parsed.getUserInfo(), host, -1, parsed.getPath(), parsed.getQuery(), null);
			}
			return null;
		} catch (Exception e) {
			return null;
		}
	}

	private static boolean registerPngBytes(String cacheKey, Identifier textureId, byte[] pngBytes, long epoch) {
		try {
			if (SESSION_EPOCH.get() != epoch) {
				return false;
			}
			SkinValidator.ValidatedSkin validated = SkinValidator.validateAndNormalize(
					pngBytes, SkinValidator.MAX_NETWORK_BYTES);
			NativeImage image = NativeImage.read(validated.pngBytes());
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				if (SESSION_EPOCH.get() != epoch) {
					image.close();
					return;
				}
				DynamicTexture texture = new DynamicTexture(() -> textureId.toString(), image);
				mc.getTextureManager().register(textureId, texture);
				LOADED_TEXTURES.put(cacheKey, textureId);
				FAILED_UNTIL_NANOS.remove(cacheKey);
				SoulMateMod.LOGGER.info("Registered client DynamicTexture {} for {}", textureId, cacheKey);
			});
			return true;
		} catch (Exception e) {
			SoulMateMod.LOGGER.warn("Failed to decode companion skin {}: {}", cacheKey, e.getMessage());
			FAILED_UNTIL_NANOS.put(cacheKey, System.nanoTime() + FAILURE_BACKOFF_NANOS);
			return false;
		}
	}

	private static boolean tryStartInFlight(String key) {
		long now = System.nanoTime();
		Long existingDeadline = IN_FLIGHT_DEADLINES.get(key);
		if (existingDeadline != null && now < existingDeadline) {
			return false;
		}
		long nextDeadline = now + IN_FLIGHT_TIMEOUT_NANOS;
		if (existingDeadline == null) {
			return IN_FLIGHT_DEADLINES.putIfAbsent(key, nextDeadline) == null;
		}
		return IN_FLIGHT_DEADLINES.replace(key, existingDeadline, nextDeadline);
	}

	private static boolean isBackedOff(String key) {
		Long until = FAILED_UNTIL_NANOS.get(key);
		if (until == null) {
			return false;
		}
		if (System.nanoTime() >= until) {
			FAILED_UNTIL_NANOS.remove(key, until);
			return false;
		}
		return true;
	}

	private static Identifier fallbackForModel(SkinRef ref) {
		return ref.modelType().isSlim() ? ALEX_SKIN : STEVE_SKIN;
	}

	public static void clearSessionCache() {
		SESSION_EPOCH.incrementAndGet();
		Minecraft mc = Minecraft.getInstance();
		for (Identifier texId : LOADED_TEXTURES.values()) {
			mc.execute(() -> mc.getTextureManager().release(texId));
		}
		LOADED_TEXTURES.clear();
		IN_FLIGHT_DEADLINES.clear();
		FAILED_UNTIL_NANOS.clear();
	}

	public static void shutdown() {
		clearSessionCache();
		IO_EXECUTOR.shutdownNow();
	}
}
