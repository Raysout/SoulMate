package com.soulmate.api.dialogue;

import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Set;

/**
 * Immutable, server-captured snapshot passed to a {@link DialogueProvider} on a background thread.
 * Must NEVER hold references to live Minecraft entities, levels, or players.
 */
public record DialogueContext(
		String companionName,
		String ownerName,
		String genderId,
		String personalitySummary,
		String stateSummary,
		String memorySummary,
		String bondTier,
		String favoriteFood,
		Set<Identifier> unlockedSkills,
		List<String> waypoints,
		List<DialogueToolSpec> availableTools,
		List<DialogueTurn> recentHistory,
		String playerMessage,
		String languageCode) {

	public DialogueContext {
		companionName = companionName != null && !companionName.isBlank() ? companionName : "Friend";
		ownerName = ownerName != null && !ownerName.isBlank() ? ownerName : "Player";
		genderId = genderId != null ? genderId : "soulmate:male";
		personalitySummary = personalitySummary != null ? personalitySummary : "balanced";
		stateSummary = stateSummary != null ? stateSummary : "";
		memorySummary = memorySummary != null ? memorySummary : "";
		bondTier = bondTier != null ? bondTier : "STRANGER";
		favoriteFood = favoriteFood != null ? favoriteFood : "";
		unlockedSkills = unlockedSkills != null ? Set.copyOf(unlockedSkills) : Set.of();
		waypoints = waypoints != null ? List.copyOf(waypoints) : List.of();
		availableTools = availableTools != null ? List.copyOf(availableTools) : List.of();
		recentHistory = recentHistory != null ? List.copyOf(recentHistory) : List.of();
		playerMessage = playerMessage != null ? playerMessage.trim() : "";
		languageCode = languageCode != null && !languageCode.isBlank() ? languageCode : "en";
	}
}
