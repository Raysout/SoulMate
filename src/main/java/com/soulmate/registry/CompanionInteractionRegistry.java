package com.soulmate.registry;

import com.soulmate.SoulMateMod;
import com.soulmate.api.interaction.CompanionHitZone;
import com.soulmate.api.interaction.CompanionInteractionDefinition;
import com.soulmate.api.interaction.InteractionKind;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry of tactile and mini-cutscene companion interactions (12 built-in + addon extensions).
 */
public final class CompanionInteractionRegistry {
	private final Map<Identifier, CompanionInteractionDefinition> entries = new ConcurrentHashMap<>();

	public void register(CompanionInteractionDefinition def) {
		Objects.requireNonNull(def, "def");
		entries.put(def.id(), def);
	}

	public Optional<CompanionInteractionDefinition> get(Identifier id) {
		return id != null ? Optional.ofNullable(entries.get(id)) : Optional.empty();
	}

	public List<CompanionInteractionDefinition> allOrdered() {
		List<CompanionInteractionDefinition> list = new ArrayList<>(entries.values());
		list.sort(Comparator.comparingInt(CompanionInteractionDefinition::order).thenComparing(d -> d.id().toString()));
		return List.copyOf(list);
	}

	public int size() {
		return entries.size();
	}

	public static List<CompanionInteractionDefinition> builtinDefaults() {
		return List.of(
				// 4 Tactile (LMB-hold + aim)
				new CompanionInteractionDefinition(CompanionInteractionDefinition.PET_HEAD, InteractionKind.TACTILE,
						CompanionHitZone.HEAD_TOP, SoulMateMod.id("tactile_pet_head"), 1.2f, 40, "minecraft:feather", 10),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.PINCH_CHEEK, InteractionKind.TACTILE,
						CompanionHitZone.CHEEK, SoulMateMod.id("tactile_pinch_cheek"), 1.0f, 50, "minecraft:pink_petals", 20),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.PAT_SHOULDER, InteractionKind.TACTILE,
						CompanionHitZone.SHOULDER, SoulMateMod.id("tactile_pat_shoulder"), 1.1f, 40, "minecraft:golden_apple", 30),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.RUFFLE_HAIR, InteractionKind.TACTILE,
						CompanionHitZone.HAIR_BACK, SoulMateMod.id("tactile_ruffle_hair"), 1.0f, 45, "minecraft:brush", 40),

				// 8 Animated Mini-Cutscenes
				new CompanionInteractionDefinition(CompanionInteractionDefinition.HUG, InteractionKind.CUTSCENE,
						CompanionHitZone.TORSO, SoulMateMod.id("cutscene_hug"), 2.2f, 80, "minecraft:poppy", 50),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.HIGH_FIVE, InteractionKind.CUTSCENE,
						CompanionHitZone.TORSO, SoulMateMod.id("cutscene_high_five"), 1.2f, 60, "minecraft:blaze_powder", 60),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.GIVE_GIFT, InteractionKind.CUTSCENE,
						CompanionHitZone.TORSO, SoulMateMod.id("cutscene_give_gift"), 1.8f, 60, "minecraft:rose_bush", 70),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.DANCE_TOGETHER, InteractionKind.CUTSCENE,
						CompanionHitZone.TORSO, SoulMateMod.id("cutscene_dance_together"), 2.4f, 80, "minecraft:music_disc_cat", 80),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.SIT_BY_CAMPFIRE, InteractionKind.CUTSCENE,
						CompanionHitZone.TORSO, SoulMateMod.id("cutscene_sit_campfire"), 2.6f, 100, "minecraft:campfire", 90),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.SHARE_MEAL, InteractionKind.CUTSCENE,
						CompanionHitZone.TORSO, SoulMateMod.id("cutscene_share_meal"), 1.8f, 80, "minecraft:cooked_beef", 100),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.CHEER_UP, InteractionKind.CUTSCENE,
						CompanionHitZone.TORSO, SoulMateMod.id("cutscene_cheer_up"), 1.8f, 80, "minecraft:sunflower", 110),
				new CompanionInteractionDefinition(CompanionInteractionDefinition.APOLOGIZE, InteractionKind.CUTSCENE,
						CompanionHitZone.TORSO, SoulMateMod.id("cutscene_apologize"), 2.0f, 80, "minecraft:white_tulip", 120)
		);
	}
}
