package com.soulmate.api.mind.reaction;

/**
 * Broad domain of a data-driven companion reaction rule.
 */
public enum ReactionDomain {
	ENVIRONMENT("environment"),
	PLAYER("player");

	private final String serializedName;

	ReactionDomain(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static ReactionDomain fromName(String raw) {
		if ("player".equalsIgnoreCase(raw)) {
			return PLAYER;
		}
		return ENVIRONMENT;
	}
}
