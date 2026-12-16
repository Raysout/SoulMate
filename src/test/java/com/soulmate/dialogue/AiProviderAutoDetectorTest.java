package com.soulmate.dialogue;

import com.soulmate.core.dialogue.AiProviderAutoDetector;
import com.soulmate.core.dialogue.AiSecretResolver;
import com.soulmate.core.dialogue.DialogueService;
import com.soulmate.core.dialogue.LocalLlmProvider;
import com.soulmate.core.dialogue.OfflineFallbackProvider;
import com.soulmate.core.dialogue.OpenAiCompatProvider;
import com.soulmate.registry.DialogueProviderRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

final class AiProviderAutoDetectorTest {

	@Test
	void detectsMajorProvidersFromKeyPrefixes() {
		var groq = AiProviderAutoDetector.detect("gsk_test1234567890").orElseThrow();
		assertEquals("groq", groq.providerId());
		assertEquals("https://api.groq.com/openai/v1/chat/completions", groq.endpointUrl());
		assertEquals("llama-3.1-8b-instant", groq.defaultModel());

		var gemini = AiProviderAutoDetector.detect("AIzaSyTestKey123456").orElseThrow();
		assertEquals("gemini", gemini.providerId());
		assertTrue(gemini.endpointUrl().contains("generativelanguage.googleapis.com"));
		assertEquals("gemini-2.5-flash", gemini.defaultModel());

		var openrouter = AiProviderAutoDetector.detect("sk-or-v1-abc123456789").orElseThrow();
		assertEquals("openrouter", openrouter.providerId());
		assertTrue(openrouter.endpointUrl().contains("openrouter.ai"));

		var cerebras = AiProviderAutoDetector.detect("csk-test123456789").orElseThrow();
		assertEquals("cerebras", cerebras.providerId());

		var openai = AiProviderAutoDetector.detect("sk-proj-test123456789").orElseThrow();
		assertEquals("openai", openai.providerId());

		assertTrue(AiProviderAutoDetector.detect("short").isEmpty());
	}

	@Test
	void secretResolverSavesReadsAndClearsKey(@TempDir Path tempDir) {
		Path secretFile = tempDir.resolve("soulmate.secret");
		try {
			AiSecretResolver.setForTesting(k -> null, () -> secretFile);
			assertTrue(AiSecretResolver.resolveApiKey().isEmpty());

			assertTrue(AiSecretResolver.saveApiKey("gsk_demo_secret_key_value"));
			assertEquals(Optional.of("gsk_demo_secret_key_value"), AiSecretResolver.resolveApiKey());

			assertTrue(AiSecretResolver.saveApiKey(""));
			assertTrue(AiSecretResolver.resolveApiKey().isEmpty());
		} finally {
			AiSecretResolver.resetDefaults();
		}
	}

	@Test
	void providerSelectionAlwaysPlacesOfflineFallbackStrictlyLast() {
		DialogueProviderRegistry reg = new DialogueProviderRegistry();
		reg.register(new LocalLlmProvider());
		reg.register(new OpenAiCompatProvider());
		reg.register(new OfflineFallbackProvider());

		var apiOrder = DialogueService.selectProviders(reg, "api");
		assertEquals(3, apiOrder.size());
		assertEquals("api", apiOrder.get(0).modeKey());
		assertEquals("local", apiOrder.get(1).modeKey());
		assertEquals("offline", apiOrder.get(2).modeKey());

		var localOrder = DialogueService.selectProviders(reg, "local");
		assertEquals(3, localOrder.size());
		assertEquals("local", localOrder.get(0).modeKey());
		assertEquals("api", localOrder.get(1).modeKey());
		assertEquals("offline", localOrder.get(2).modeKey());

		var offlineOrder = DialogueService.selectProviders(reg, "offline");
		assertEquals(1, offlineOrder.size());
		assertEquals("offline", offlineOrder.get(0).modeKey());
	}
}
