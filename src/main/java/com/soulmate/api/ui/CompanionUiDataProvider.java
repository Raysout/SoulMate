package com.soulmate.api.ui;

import com.soulmate.api.CompanionView;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.function.Function;

/**
 * Pluggable server-to-client UI data section registered via {@code SoulMateRegistries#registerUiDataProvider}.
 * Lets future stages (Skills, Dialogue) and third-party addons sync custom state to client UI tabs and HUD widgets
 * without modifying core network packets or {@code CompanionMenuScreen}.
 */
public record CompanionUiDataProvider(
		Identifier id,
		Function<CompanionView, String> extractor) {

	public CompanionUiDataProvider {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(extractor, "extractor");
	}
}
