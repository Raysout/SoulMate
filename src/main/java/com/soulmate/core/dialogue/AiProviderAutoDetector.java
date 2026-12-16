package com.soulmate.core.dialogue;

import java.util.Optional;

/**
 * Automatically detects the LLM provider, OpenAI-compatible chat-completions endpoint,
 * and recommended default model from a raw API key prefix so players only need to paste their key.
 */
public final class AiProviderAutoDetector {

	public record DetectedProvider(
			String providerId,
			String displayName,
			String endpointUrl,
			String defaultModel) {
	}

	public static final String DEFAULT_OPENAI_ENDPOINT = "https://api.openai.com/v1/chat/completions";

	private AiProviderAutoDetector() {
	}

	public static Optional<DetectedProvider> detect(String rawKey) {
		if (rawKey == null) {
			return Optional.empty();
		}
		String key = rawKey.trim();
		if (key.length() < 8) {
			return Optional.empty();
		}
		if (key.startsWith("gsk_")) {
			return Optional.of(new DetectedProvider(
					"groq",
					"Groq",
					"https://api.groq.com/openai/v1/chat/completions",
					"llama-3.1-8b-instant"));
		}
		if (key.startsWith("AIza")) {
			return Optional.of(new DetectedProvider(
					"gemini",
					"Google Gemini",
					"https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
					"gemini-2.5-flash"));
		}
		if (key.startsWith("sk-or-")) {
			return Optional.of(new DetectedProvider(
					"openrouter",
					"OpenRouter",
					"https://openrouter.ai/api/v1/chat/completions",
					"meta-llama/llama-3.3-70b-instruct:free"));
		}
		if (key.startsWith("csk-")) {
			return Optional.of(new DetectedProvider(
					"cerebras",
					"Cerebras",
					"https://api.cerebras.ai/v1/chat/completions",
					"llama-3.3-70b"));
		}
		if (key.startsWith("hf_")) {
			return Optional.of(new DetectedProvider(
					"huggingface",
					"HuggingFace",
					"https://router.huggingface.co/v1/chat/completions",
					"meta-llama/Llama-3.3-70B-Instruct"));
		}
		if (key.startsWith("xai-")) {
			return Optional.of(new DetectedProvider(
					"xai",
					"xAI (Grok)",
					"https://api.x.ai/v1/chat/completions",
					"grok-3-mini"));
		}
		if (key.startsWith("sk-")) {
			return Optional.of(new DetectedProvider(
					"openai",
					"OpenAI",
					DEFAULT_OPENAI_ENDPOINT,
					"gpt-4o-mini"));
		}
		return Optional.empty();
	}
}
