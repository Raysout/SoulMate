package com.soulmate.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class LocalizationParityTest {
	@Test
	void enUsAndRuRuHaveExactKeyParityAndNoBlankValues() throws Exception {
		JsonObject en = loadLang("/assets/soulmate/lang/en_us.json");
		JsonObject ru = loadLang("/assets/soulmate/lang/ru_ru.json");

		Set<String> enKeys = new TreeSet<>(en.keySet());
		Set<String> ruKeys = new TreeSet<>(ru.keySet());
		assertEquals(enKeys, ruKeys, "en_us.json and ru_ru.json must have identical localization keys");

		for (Map.Entry<String, JsonElement> e : en.entrySet()) {
			assertFalse(e.getValue().getAsString().isBlank(), "Blank en_us value for key " + e.getKey());
		}
		for (Map.Entry<String, JsonElement> e : ru.entrySet()) {
			assertFalse(e.getValue().getAsString().isBlank(), "Blank ru_ru value for key " + e.getKey());
		}
	}

	private static JsonObject loadLang(String resourcePath) throws Exception {
		try (InputStream in = LocalizationParityTest.class.getResourceAsStream(resourcePath)) {
			assertNotNull(in, "Missing lang file: " + resourcePath);
			try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				return JsonParser.parseReader(reader).getAsJsonObject();
			}
		}
	}
}
