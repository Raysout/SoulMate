package com.soulmate.client.ui;

import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Zero-leak UI formatter ensuring every enum, identifier, fact, item, waypoint, and grammatical gender
 * renders cleanly in the active client locale with graceful fallback for third-party addons.
 */
public final class CompanionUiFormatters {
	private CompanionUiFormatters() {
	}

	private static boolean hasKey(String key) {
		return Language.getInstance().has(key);
	}

	public static boolean isFemale(ProfileComponent profile) {
		if (profile == null) {
			return false;
		}
		return SoulMateRegistriesImpl.instance().genderProfiles().get(profile.genderId())
				.map(GenderProfile::femaleModel)
				.orElse(ProfileComponent.GENDER_FEMALE.equals(profile.genderId()));
	}

	public static String genderSuffix(boolean female) {
		return female ? "female" : "male";
	}

	public static Component genderDisplay(ProfileComponent profile) {
		if (profile == null) {
			return Component.translatable("gender.soulmate.male");
		}
		String key = "gender." + profile.genderId().getNamespace() + "." + profile.genderId().getPath();
		if (hasKey(key)) {
			return Component.translatable(key);
		}
		return Component.literal(SoulMateRegistriesImpl.instance().genderProfiles()
				.get(profile.genderId())
				.map(GenderProfile::displayName)
				.orElse(profile.genderId().getPath()));
	}

	public static Component voicePackDisplay(Identifier voicePackId) {
		if (voicePackId == null) {
			return Component.translatable("screen.soulmate.common.none");
		}
		String key = "voice." + voicePackId.getNamespace() + "." + voicePackId.getPath();
		if (hasKey(key)) {
			return Component.translatable(key);
		}
		return Component.literal(SoulMateRegistriesImpl.instance().voicePacks()
				.get(voicePackId)
				.map(v -> v.displayName())
				.orElse(voicePackId.getPath()));
	}

	public static Component skinSourceDisplay(Identifier sourceId) {
		if (sourceId == null) {
			return Component.translatable("skin_source.soulmate.preset");
		}
		String key = "skin_source." + sourceId.getNamespace() + "." + sourceId.getPath();
		if (hasKey(key)) {
			return Component.translatable(key);
		}
		return Component.literal(SoulMateRegistriesImpl.instance().skinSources()
				.get(sourceId)
				.map(s -> s.displayName())
				.orElse(sourceId.getPath()));
	}

	public static Component skinModelDisplay(SkinModelType modelType) {
		if (modelType == null) {
			return Component.translatable("skin_model.soulmate.wide");
		}
		String key = "skin_model.soulmate." + modelType.name().toLowerCase(Locale.ROOT);
		return hasKey(key) ? Component.translatable(key) : Component.literal(modelType.name());
	}

	public static Component stanceDisplay(String stanceName) {
		return Component.translatable(CompanionStance.fromName(stanceName).translationKey());
	}

	public static Component bondTier(String rawTier, boolean female) {
		String norm = rawTier == null ? "stranger" : rawTier.trim().toLowerCase(Locale.ROOT);
		String key = "bond.soulmate." + norm + "." + genderSuffix(female);
		if (hasKey(key)) {
			return Component.translatable(key);
		}
		return Component.literal(norm);
	}

	public static Component mood(float moodValue, boolean female) {
		String band = moodValue >= 0.7f ? "happy" : (moodValue >= 0.4f ? "calm" : "tired");
		return Component.translatable("screen.soulmate.mood." + band + "." + genderSuffix(female));
	}

	public static List<Component> traitChips(String csvTraits, boolean female) {
		if (csvTraits == null || csvTraits.isBlank()) {
			return List.of(Component.translatable("trait.soulmate.balanced." + genderSuffix(female)));
		}
		String[] parts = csvTraits.split(",");
		List<Component> out = new ArrayList<>(Math.min(3, parts.length));
		for (String raw : parts) {
			String norm = raw.trim().toLowerCase(Locale.ROOT);
			if (norm.isEmpty()) {
				continue;
			}
			String key = "trait.soulmate." + norm + "." + genderSuffix(female);
			out.add(hasKey(key) ? Component.translatable(key) : Component.literal(norm));
			if (out.size() >= 3) {
				break;
			}
		}
		return out.isEmpty()
				? List.of(Component.translatable("trait.soulmate.balanced." + genderSuffix(female)))
				: out;
	}

	public static Component activityStatus(String rawSummary, boolean female) {
		if (rawSummary == null || rawSummary.isBlank() || "Idle".equalsIgnoreCase(rawSummary.trim())) {
			return Component.translatable("screen.soulmate.menu.idle." + genderSuffix(female));
		}
		String s = rawSummary.trim();
		if ("Cancelled".equalsIgnoreCase(s)) {
			return Component.translatable("screen.soulmate.status.cancelled");
		}
		if ("Completed".equalsIgnoreCase(s)) {
			return Component.translatable("screen.soulmate.status.completed");
		}
		if ("Failed".equalsIgnoreCase(s)) {
			return Component.translatable("screen.soulmate.status.failed");
		}
		if (s.startsWith("task:")) {
			Identifier id = Identifier.tryParse(s.substring(5));
			if (id != null) {
				String key = "task." + id.getNamespace() + "." + id.getPath() + ".name";
				return hasKey(key) ? Component.translatable(key) : Component.literal(id.getPath());
			}
		}
		if (s.startsWith("req:")) {
			Identifier id = Identifier.tryParse(s.substring(4));
			if (id != null) {
				String key = "request." + id.getNamespace() + "." + id.getPath() + ".name";
				return hasKey(key) ? Component.translatable(key) : Component.literal(id.getPath());
			}
		}
		String legacyTaskKey = "task.soulmate." + s + ".name";
		if (hasKey(legacyTaskKey)) {
			return Component.translatable(legacyTaskKey);
		}
		return Component.literal(s);
	}

	public static boolean isActiveOrder(String rawSummary) {
		if (rawSummary == null || rawSummary.isBlank()) {
			return false;
		}
		String s = rawSummary.trim();
		return s.startsWith("task:") || s.startsWith("req:") || s.startsWith("Ask:");
	}

	public static Component itemDisplayName(String itemId) {
		if (itemId == null || itemId.isBlank()) {
			return Component.translatable("screen.soulmate.common.none");
		}
		Identifier id = Identifier.tryParse(itemId.trim());
		if (id != null) {
			Item item = BuiltInRegistries.ITEM.getValue(id);
			if (item != null && item != Items.AIR) {
				return item.getName(item.getDefaultInstance());
			}
		}
		return Component.literal(itemId);
	}

	public static Component waypointDisplayName(String wpName) {
		if (wpName == null || wpName.isBlank()) {
			return Component.translatable("screen.soulmate.common.none");
		}
		String key = "waypoint.soulmate." + wpName.trim().toLowerCase(Locale.ROOT);
		return hasKey(key) ? Component.translatable(key) : Component.literal(wpName);
	}

	public static Component formatFact(String rawKeyEqVal, boolean female) {
		if (rawKeyEqVal == null || rawKeyEqVal.isBlank()) {
			return Component.empty();
		}
		int eq = rawKeyEqVal.indexOf('=');
		if (eq <= 0 || eq >= rawKeyEqVal.length() - 1) {
			return Component.literal(rawKeyEqVal);
		}
		String key = rawKeyEqVal.substring(0, eq).trim().toLowerCase(Locale.ROOT);
		String val = rawKeyEqVal.substring(eq + 1).trim();
		return switch (key) {
			case "bond_tier" -> Component.translatable("fact.soulmate.bond_tier", bondTier(val, female));
			case "owner_favorite_food" -> Component.translatable("fact.soulmate.owner_favorite_food", itemDisplayName(val));
			case "owner_playstyle" -> {
				String roleKey = "role.soulmate." + val.toLowerCase(Locale.ROOT);
				Component roleText = hasKey(roleKey) ? Component.translatable(roleKey) : Component.literal(val);
				yield Component.translatable("fact.soulmate.owner_playstyle", roleText);
			}
			case "preferred_stance" -> Component.translatable("fact.soulmate.preferred_stance", stanceDisplay(val));
			case "shared_rituals" -> Component.translatable("fact.soulmate.shared_rituals", val);
			case "skill_level" -> Component.translatable("fact.soulmate.skill_level", val);
			case "cherished_gifts" -> {
				String[] ids = val.split(",");
				StringBuilder names = new StringBuilder();
				for (int i = 0; i < Math.min(3, ids.length); i++) {
					if (i > 0) {
						names.append(", ");
					}
					names.append(itemDisplayName(ids[i]).getString());
				}
				yield Component.translatable("fact.soulmate.cherished_gifts", names.toString());
			}
			default -> {
				if (key.startsWith("waypoint:")) {
					yield Component.translatable("fact.soulmate.waypoint", waypointDisplayName(key.substring(9)), val);
				}
				yield Component.literal(key + ": " + val);
			}
		};
	}
}
