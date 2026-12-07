package com.soulmate.api.mind;

import com.mojang.serialization.Codec;

import java.util.Locale;

/**
 * Behavioral autonomy stance chosen by the owner:
 * <ul>
 *   <li>{@link #FOLLOW} — classic loyal companion: follows the owner and acts naturally nearby.</li>
 *   <li>{@link #STAY} — holds position around an anchor spot (within 8 blocks), never following or teleporting away.</li>
 *   <li>{@link #ASSIST} — stays with the owner while boosting proactive exploration, protection, and helpfulness.</li>
 * </ul>
 */
public enum CompanionStance {
	FOLLOW("follow", "stance.soulmate.follow"),
	STAY("stay", "stance.soulmate.stay"),
	ASSIST("assist", "stance.soulmate.assist");

	public static final Codec<CompanionStance> CODEC =
			Codec.STRING.xmap(CompanionStance::fromName, CompanionStance::serializedName);

	private final String serializedName;
	private final String translationKey;

	CompanionStance(String serializedName, String translationKey) {
		this.serializedName = serializedName;
		this.translationKey = translationKey;
	}

	public String serializedName() {
		return serializedName;
	}

	public String translationKey() {
		return translationKey;
	}

	public CompanionStance next() {
		return switch (this) {
			case FOLLOW -> STAY;
			case STAY -> ASSIST;
			case ASSIST -> FOLLOW;
		};
	}

	public static CompanionStance fromName(String raw) {
		if (raw == null || raw.isBlank()) {
			return FOLLOW;
		}
		return switch (raw.trim().toLowerCase(Locale.ROOT)) {
			case "stay" -> STAY;
			case "assist" -> ASSIST;
			default -> FOLLOW;
		};
	}
}
