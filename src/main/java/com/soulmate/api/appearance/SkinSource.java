package com.soulmate.api.appearance;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Registered skin source type (e.g., preset, uploaded local PNG file, player username).
 */
public record SkinSource(Identifier id, String displayName, boolean requiresTextInput) {
	public SkinSource {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(displayName, "displayName");
	}
}
