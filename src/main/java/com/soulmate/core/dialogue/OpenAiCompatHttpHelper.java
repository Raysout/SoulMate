package com.soulmate.core.dialogue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.api.dialogue.DialogueTurn;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared OpenAI-compatible {@code /v1/chat/completions} HTTP helper used by both
 * {@link LocalLlmProvider} (Ollama / LM Studio / llama.cpp) and {@link OpenAiCompatProvider}.
 * Automatically discovers a working chat model via {@code GET /models} if the configured model returns 404/decommissioned.
 */
final class OpenAiCompatHttpHelper {
	private static final HttpClient SHARED_CLIENT = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(5))
			.build();
	private static final Map<String, String> DISCOVERED_MODEL_CACHE = new ConcurrentHashMap<>();

	private OpenAiCompatHttpHelper() {
	}

	static void clearDiscoveredModelCache() {
		DISCOVERED_MODEL_CACHE.clear();
	}

	static DialogueResponse callChatCompletions(
			String endpointUrl,
			String model,
			String bearerApiKeyOrNull,
			int timeoutSeconds,
			int maxTokens,
			DialogueContext ctx,
			String providerId) throws Exception {
		String activeModel = DISCOVERED_MODEL_CACHE.getOrDefault(endpointUrl, model);
		HttpResponse<String> response = sendChatRequest(
				endpointUrl, activeModel, bearerApiKeyOrNull, timeoutSeconds, maxTokens, ctx);
		int status = response.statusCode();

		// Self-healing: if model was not found / decommissioned (404/400), query GET /models and retry once
		if ((status == 404 || status == 400) && isModelNotFoundError(response.body())) {
			Optional<String> discovered = discoverBestChatModel(endpointUrl, bearerApiKeyOrNull, timeoutSeconds);
			if (discovered.isPresent() && !discovered.get().equals(activeModel)) {
				String replacement = discovered.get();
				SoulMateMod.LOGGER.info("Auto-discovered working LLM model '{}' for {} (replacing '{}').",
						replacement, endpointUrl, activeModel);
				DISCOVERED_MODEL_CACHE.put(endpointUrl, replacement);
				response = sendChatRequest(endpointUrl, replacement, bearerApiKeyOrNull, timeoutSeconds, maxTokens, ctx);
				status = response.statusCode();
			}
		}

		if (status < 200 || status >= 300) {
			String errBody = response.body();
			String snippet = errBody != null ? errBody.replaceAll("\\s+", " ").trim() : "";
			if (snippet.length() > 160) {
				snippet = snippet.substring(0, 160) + "...";
			}
			throw new IllegalStateException("LLM endpoint returned HTTP " + status + (snippet.isEmpty() ? "" : ": " + snippet));
		}

		String content = extractAssistantContent(response.body());
		if (content.isBlank()) {
			throw new IllegalStateException("LLM endpoint returned empty assistant content");
		}
		return IntentBridge.parseResponse(content, providerId);
	}

	private static HttpResponse<String> sendChatRequest(
			String endpointUrl,
			String model,
			String bearerApiKeyOrNull,
			int timeoutSeconds,
			int maxTokens,
			DialogueContext ctx) throws Exception {
		JsonObject body = new JsonObject();
		body.addProperty("model", model);
		body.addProperty("temperature", 0.5);
		body.addProperty("max_tokens", maxTokens);

		JsonArray messages = new JsonArray();
		messages.add(msg("system", DialogueToolSchemaBuilder.buildSystemPrompt(ctx)));
		for (DialogueTurn turn : ctx.recentHistory()) {
			messages.add(msg(turn.isPlayer() ? "user" : "assistant", turn.text()));
		}
		messages.add(msg("user", ctx.playerMessage()));
		body.add("messages", messages);

		HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
				.uri(URI.create(endpointUrl))
				.timeout(Duration.ofSeconds(Math.max(3, timeoutSeconds)))
				.header("Content-Type", "application/json")
				.header("Accept", "application/json")
				.header("User-Agent", "SoulMate-MC/1.0")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
		if (bearerApiKeyOrNull != null && !bearerApiKeyOrNull.isBlank()) {
			reqBuilder.header("Authorization", "Bearer " + bearerApiKeyOrNull);
		}
		return SHARED_CLIENT.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
	}

	static Optional<String> discoverBestChatModel(String chatEndpointUrl, String bearerApiKeyOrNull, int timeoutSeconds) {
		try {
			String modelsUrl = deriveModelsEndpoint(chatEndpointUrl);
			if (modelsUrl == null) {
				return Optional.empty();
			}
			HttpRequest.Builder req = HttpRequest.newBuilder()
					.uri(URI.create(modelsUrl))
					.timeout(Duration.ofSeconds(Math.min(8, Math.max(3, timeoutSeconds))))
					.header("Accept", "application/json")
					.header("User-Agent", "SoulMate-MC/1.0")
					.GET();
			if (bearerApiKeyOrNull != null && !bearerApiKeyOrNull.isBlank()) {
				req.header("Authorization", "Bearer " + bearerApiKeyOrNull);
			}
			HttpResponse<String> resp = SHARED_CLIENT.send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
				return Optional.empty();
			}
			return pickBestChatModelFromJson(resp.body());
		} catch (Exception ignored) {
			return Optional.empty();
		}
	}

	static Optional<String> pickBestChatModelFromJson(String rawModelsJson) {
		if (rawModelsJson == null || rawModelsJson.isBlank()) {
			return Optional.empty();
		}
		try {
			JsonElement parsed = JsonParser.parseString(rawModelsJson);
			if (parsed == null || !parsed.isJsonObject()) {
				return Optional.empty();
			}
			JsonObject root = parsed.getAsJsonObject();
			if (!root.has("data") || !root.get("data").isJsonArray()) {
				return Optional.empty();
			}
			List<String> candidates = new ArrayList<>();
			for (JsonElement el : root.getAsJsonArray("data")) {
				if (!el.isJsonObject()) {
					continue;
				}
				JsonObject o = el.getAsJsonObject();
				if (o.has("id") && o.get("id").isJsonPrimitive()) {
					String id = o.get("id").getAsString().trim();
					if (!id.isEmpty() && isChatCapableModelId(id)) {
						candidates.add(id);
					}
				}
			}
			if (candidates.isEmpty()) {
				return Optional.empty();
			}
			candidates.sort(Comparator.comparingInt(OpenAiCompatHttpHelper::scoreModelId).reversed());
			return Optional.of(candidates.get(0));
		} catch (Exception ignored) {
			return Optional.empty();
		}
	}

	private static boolean isModelNotFoundError(String body) {
		if (body == null || body.isBlank()) {
			return true;
		}
		String low = body.toLowerCase(Locale.ROOT);
		return low.contains("model_not_found")
				|| low.contains("does not exist")
				|| low.contains("decommissioned")
				|| low.contains("not_found")
				|| low.contains("unknown model");
	}

	private static String deriveModelsEndpoint(String chatEndpointUrl) {
		if (chatEndpointUrl == null || chatEndpointUrl.isBlank()) {
			return null;
		}
		int idx = chatEndpointUrl.indexOf("/chat/completions");
		if (idx > 0) {
			return chatEndpointUrl.substring(0, idx) + "/models";
		}
		return null;
	}

	private static boolean isChatCapableModelId(String id) {
		String low = id.toLowerCase(Locale.ROOT);
		return !(low.contains("whisper")
				|| low.contains("tts")
				|| low.contains("guard")
				|| low.contains("safeguard")
				|| low.contains("embed")
				|| low.contains("rerank")
				|| low.contains("moderation")
				|| low.contains("audio")
				|| low.contains("speech")
				|| low.contains("dall-e")
				|| low.contains("playai")
				|| low.contains("orpheus")
				|| low.contains("distil-whisper"));
	}

	private static int scoreModelId(String id) {
		String low = id.toLowerCase(Locale.ROOT);
		if (low.contains("llama-3.1-8b-instant")) return 100;
		if (low.contains("llama-3.3-70b")) return 95;
		if (low.contains("llama-4")) return 92;
		if (low.contains("qwen")) return 88;
		if (low.contains("gpt-oss-20b")) return 85;
		if (low.contains("gpt-oss-120b")) return 84;
		if (low.contains("gemini-2.5-flash")) return 90;
		if (low.contains("gpt-4o-mini")) return 88;
		if (low.contains("gemma")) return 75;
		if (low.contains("llama")) return 70;
		return 50;
	}

	static String extractAssistantContent(String rawHttpBody) {
		if (rawHttpBody == null || rawHttpBody.isBlank()) {
			return "";
		}
		JsonElement parsed = JsonParser.parseString(rawHttpBody);
		if (parsed == null || !parsed.isJsonObject()) {
			return "";
		}
		JsonObject root = parsed.getAsJsonObject();
		if (root.has("choices") && root.get("choices").isJsonArray()) {
			JsonArray choices = root.getAsJsonArray("choices");
			if (!choices.isEmpty() && choices.get(0).isJsonObject()) {
				JsonObject first = choices.get(0).getAsJsonObject();
				if (first.has("message") && first.get("message").isJsonObject()) {
					JsonObject message = first.getAsJsonObject("message");
					if (message.has("content") && message.get("content").isJsonPrimitive()) {
						return message.get("content").getAsString().trim();
					}
				}
			}
		}
		if (root.has("message") && root.get("message").isJsonObject()) {
			JsonObject message = root.getAsJsonObject("message");
			if (message.has("content") && message.get("content").isJsonPrimitive()) {
				return message.get("content").getAsString().trim();
			}
		}
		return "";
	}

	private static JsonObject msg(String role, String content) {
		JsonObject o = new JsonObject();
		o.addProperty("role", role);
		o.addProperty("content", content != null ? content : "");
		return o;
	}
}
