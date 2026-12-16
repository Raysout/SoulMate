package com.soulmate.api.dialogue;

import net.minecraft.resources.Identifier;

/**
 * Pluggable AI / offline dialogue backend registered via {@code SoulMateRegistries#registerDialogueProvider}.
 * Invoked exclusively on background daemon threads with an immutable {@link DialogueContext}.
 */
public interface DialogueProvider {
	Identifier id();

	/**
	 * Lower value means higher priority when {@code aiMode == "auto"}.
	 */
	int priority();

	/**
	 * Logical mode bucket: {@code "local"}, {@code "api"}, {@code "offline"}, or addon-defined key.
	 */
	String modeKey();

	/**
	 * Fast non-blocking check whether this provider is configured and ready to be attempted.
	 */
	boolean isAvailable();

	/**
	 * Generates a reply (and optional {@link ActionIntent}) for the given immutable context.
	 */
	DialogueResponse respond(DialogueContext context) throws Exception;
}
