package com.soulmate.api.interaction;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Registry definition for a tactile or mini-cutscene interaction with a SoulMate companion.
 */
public record CompanionInteractionDefinition(
		Identifier id,
		InteractionKind kind,
		CompanionHitZone hitZone,
		Identifier clipId,
		float durationSeconds,
		int cooldownTicks,
		String iconItemId,
		int order) {

	// 4 Interactive Tactile Actions (LMB-hold + aim movement)
	public static final Identifier PET_HEAD = Identifier.fromNamespaceAndPath("soulmate", "pet_head");
	public static final Identifier PINCH_CHEEK = Identifier.fromNamespaceAndPath("soulmate", "pinch_cheek");
	public static final Identifier PAT_SHOULDER = Identifier.fromNamespaceAndPath("soulmate", "pat_shoulder");
	public static final Identifier RUFFLE_HAIR = Identifier.fromNamespaceAndPath("soulmate", "ruffle_hair");

	// 8 Animated Mini-Cutscenes
	public static final Identifier HUG = Identifier.fromNamespaceAndPath("soulmate", "hug");
	public static final Identifier HIGH_FIVE = Identifier.fromNamespaceAndPath("soulmate", "high_five");
	public static final Identifier GIVE_GIFT = Identifier.fromNamespaceAndPath("soulmate", "give_gift");
	public static final Identifier DANCE_TOGETHER = Identifier.fromNamespaceAndPath("soulmate", "dance_together");
	public static final Identifier SIT_BY_CAMPFIRE = Identifier.fromNamespaceAndPath("soulmate", "sit_by_campfire");
	public static final Identifier SHARE_MEAL = Identifier.fromNamespaceAndPath("soulmate", "share_meal");
	public static final Identifier CHEER_UP = Identifier.fromNamespaceAndPath("soulmate", "cheer_up");
	public static final Identifier APOLOGIZE = Identifier.fromNamespaceAndPath("soulmate", "apologize");

	public CompanionInteractionDefinition {
		Objects.requireNonNull(id, "id");
		kind = kind != null ? kind : InteractionKind.CUTSCENE;
		hitZone = hitZone != null ? hitZone : CompanionHitZone.TORSO;
		clipId = clipId != null ? clipId : id;
		durationSeconds = Float.isFinite(durationSeconds) ? Math.max(0.4f, durationSeconds) : 1.5f;
		cooldownTicks = Math.max(20, cooldownTicks);
		iconItemId = iconItemId != null && !iconItemId.isBlank() ? iconItemId : "minecraft:poppy";
	}

	public String translationKey() {
		return "interaction." + id.getNamespace() + "." + id.getPath() + ".name";
	}
}
