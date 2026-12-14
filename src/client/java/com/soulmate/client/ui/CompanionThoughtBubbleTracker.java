package com.soulmate.client.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks active 3D overhead thought bubbles per companion entity ID (with automatic 4.2s expiry)
 * and handles actionbar delivery when configured.
 */
public final class CompanionThoughtBubbleTracker {
	private static final long DISPLAY_DURATION_MS = 4200L;

	private record ThoughtEntry(Component text, long expiresAtMs) {
	}

	private static final Map<Integer, ThoughtEntry> ACTIVE = new ConcurrentHashMap<>();

	private CompanionThoughtBubbleTracker() {
	}

	public static void onReaction(int entityId, String thoughtKey, String deliveryMode) {
		if (thoughtKey == null || thoughtKey.isBlank() || "off".equalsIgnoreCase(deliveryMode)) {
			return;
		}
		Component text = Component.literal("💭 ").withStyle(ChatFormatting.GOLD)
				.append(Component.translatable(thoughtKey).withStyle(ChatFormatting.WHITE));
		if ("overhead".equalsIgnoreCase(deliveryMode) || "actionbar".equalsIgnoreCase(deliveryMode)) {
			ACTIVE.put(entityId, new ThoughtEntry(text, System.currentTimeMillis() + DISPLAY_DURATION_MS));
		}
	}

	public static Component activeThought(int entityId) {
		ThoughtEntry entry = ACTIVE.get(entityId);
		if (entry == null) {
			return null;
		}
		if (System.currentTimeMillis() > entry.expiresAtMs()) {
			ACTIVE.remove(entityId, entry);
			return null;
		}
		return entry.text();
	}

	public static void clearAll() {
		ACTIVE.clear();
	}
}
