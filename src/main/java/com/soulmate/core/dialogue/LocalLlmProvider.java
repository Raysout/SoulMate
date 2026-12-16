package com.soulmate.core.dialogue;

import com.soulmate.SoulMateMod;
import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueProvider;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

/**
 * Local LLM dialogue provider (Ollama, LM Studio, llama.cpp OpenAI-compatible server).
 * No API key required; silently falls back to next provider if local server is not running.
 */
public final class LocalLlmProvider implements DialogueProvider {
	public static final Identifier ID = SoulMateMod.id("local_llm");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int priority() {
		return 10;
	}

	@Override
	public String modeKey() {
		return "local";
	}

	@Override
	public boolean isAvailable() {
		SoulMateConfig cfg = SoulMateConfig.current();
		return cfg.aiLocalEndpoint() != null && !cfg.aiLocalEndpoint().isBlank();
	}

	@Override
	public DialogueResponse respond(DialogueContext context) throws Exception {
		SoulMateConfig cfg = SoulMateConfig.current();
		return OpenAiCompatHttpHelper.callChatCompletions(
				cfg.aiLocalEndpoint(),
				cfg.aiLocalModel(),
				null,
				cfg.aiTimeoutSeconds(),
				cfg.aiMaxTokens(),
				context,
				ID.toString());
	}
}
