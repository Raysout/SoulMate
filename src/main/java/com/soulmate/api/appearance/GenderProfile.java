package com.soulmate.api.appearance;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Registered gender profile controlling default voice pack, female model layer toggle, and default arm model.
 */
public record GenderProfile(
		Identifier id,
		String displayName,
		Identifier defaultVoicePackId,
		boolean femaleModel,
		SkinModelType defaultSkinModel) {

	public GenderProfile {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(displayName, "displayName");
		Objects.requireNonNull(defaultVoicePackId, "defaultVoicePackId");
		Objects.requireNonNull(defaultSkinModel, "defaultSkinModel");
	}
}
