package com.soulmate.core.dialogue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Resolves the external LLM API key exclusively from {@code SOULMATE_API_KEY} environment variable
 * or a git-ignored local secret file ({@code config/soulmate.secret}).
 * Never persists keys into {@code config/soulmate.json} and never logs key material.
 */
public final class AiSecretResolver {
	public static final String ENV_VAR_NAME = "SOULMATE_API_KEY";

	private static volatile Function<String, String> envLookup = System::getenv;
	private static volatile Supplier<Path> secretFileSupplier = () -> Path.of("config", "soulmate.secret");

	private AiSecretResolver() {
	}

	public static void setSecretFileSupplier(Supplier<Path> supplier) {
		if (supplier != null) {
			secretFileSupplier = supplier;
		}
	}

	public static void setForTesting(Function<String, String> envFn, Supplier<Path> fileFn) {
		envLookup = envFn != null ? envFn : System::getenv;
		secretFileSupplier = fileFn != null ? fileFn : () -> Path.of("config", "soulmate.secret");
	}

	public static void resetDefaults() {
		envLookup = System::getenv;
		secretFileSupplier = () -> Path.of("config", "soulmate.secret");
	}

	/**
	 * Persists the API key into the git-ignored {@code config/soulmate.secret} file (never {@code soulmate.json}).
	 * If {@code rawKey} is null or blank, deletes the secret file.
	 */
	public static boolean saveApiKey(String rawKey) {
		Path secretFile = secretFileSupplier.get();
		if (secretFile == null) {
			return false;
		}
		try {
			String trimmed = rawKey != null ? rawKey.trim() : "";
			if (trimmed.isEmpty()) {
				Files.deleteIfExists(secretFile);
				return true;
			}
			Path parent = secretFile.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			JsonObject obj = new JsonObject();
			obj.addProperty("apiKey", trimmed);
			Files.writeString(secretFile, obj.toString(), StandardCharsets.UTF_8);
			return true;
		} catch (Exception ignored) {
			return false;
		}
	}

	public static Optional<String> resolveApiKey() {
		String env = envLookup.apply(ENV_VAR_NAME);
		if (env != null && !env.isBlank()) {
			return Optional.of(env.trim());
		}
		Path secretFile = secretFileSupplier.get();
		if (secretFile != null && Files.isRegularFile(secretFile)) {
			try {
				String content = Files.readString(secretFile, StandardCharsets.UTF_8).trim();
				if (content.isEmpty()) {
					return Optional.empty();
				}
				if (content.startsWith("{")) {
					JsonElement parsed = JsonParser.parseString(content);
					if (parsed != null && parsed.isJsonObject()) {
						JsonObject obj = parsed.getAsJsonObject();
						if (obj.has("apiKey") && obj.get("apiKey").isJsonPrimitive()) {
							String key = obj.get("apiKey").getAsString().trim();
							return key.isEmpty() ? Optional.empty() : Optional.of(key);
						}
					}
					return Optional.empty();
				}
				return Optional.of(content);
			} catch (Exception ignored) {
				return Optional.empty();
			}
		}
		return Optional.empty();
	}
}
