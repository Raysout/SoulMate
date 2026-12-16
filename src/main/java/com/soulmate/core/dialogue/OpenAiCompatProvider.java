package com.soulmate.core.dialogue;

import com.soulmate.SoulMateMod;
import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueProvider;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * External OpenAI-compatible API dialogue provider.
 * Reads credentials strictly via {@link AiSecretResolver} ({@code SOULMATE_API_KEY} or git-ignored local secret file).
 */
public final class OpenAiCompatProvider implements DialogueProvider {
	public static final Identifier ID = SoulMateMod.id("openai_compat");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int priority() {
		return 20;
	}

	@Override
	public String modeKey() {
		return "api";
	}

	@Override
	public boolean isAvailable() {
		SoulMateConfig cfg = SoulMateConfig.current();
		return cfg.aiApiEndpoint() != null
				&& !cfg.aiApiEndpoint().isBlank()
				&& AiSecretResolver.resolveApiKey().isPresent();
	}

	@Override
	public DialogueResponse respond(DialogueContext context) throws Exception {
		Optional<String> apiKeyOpt = AiSecretResolver.resolveApiKey();
		if (apiKeyOpt.isEmpty()) {
			throw new IllegalStateException("API key not configured");
		}
		String apiKey = apiKeyOpt.get();
		SoulMateConfig cfg = SoulMateConfig.current();
		String endpoint = cfg.aiApiEndpoint();
		String model = cfg.aiApiModel();

		// Auto-detect provider if endpoint is still the default OpenAI placeholder for a non-OpenAI key
		Optional<AiProviderAutoDetector.DetectedProvider> detected = AiProviderAutoDetector.detect(apiKey);
		if (detected.isPresent()
				&& !"openai".equals(detected.get().providerId())
				&& (endpoint == null || endpoint.isBlank() || AiProviderAutoDetector.DEFAULT_OPENAI_ENDPOINT.equals(endpoint))) {
			endpoint = detected.get().endpointUrl();
			if (model == null || model.isBlank() || "gpt-4o-mini".equals(model)) {
				model = detected.get().defaultModel();
			}
		}

		return OpenAiCompatHttpHelper.callChatCompletions(
				endpoint,
				model,
				apiKey,
				cfg.aiTimeoutSeconds(),
				cfg.aiMaxTokens(),
				context,
				ID.toString());
	}
}
