package com.soulmate.api.mind;

import net.minecraft.resources.Identifier;

import java.util.Objects;

public record MemoryFact(
		Identifier moduleId,
		String key,
		String value,
		float salience,
		long gameTime) {

	public MemoryFact {
		Objects.requireNonNull(moduleId, "moduleId");
		key = key == null ? "" : key.trim();
		value = value == null ? "" : value.trim();
		salience = Math.max(0.0f, Math.min(1.0f, salience));
	}
}
