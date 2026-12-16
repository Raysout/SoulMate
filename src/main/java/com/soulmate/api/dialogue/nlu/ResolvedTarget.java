package com.soulmate.api.dialogue.nlu;

import java.util.Objects;

/**
 * Canonical block/item/tag/waypoint target resolved from a Russian or English phrase.
 */
public record ResolvedTarget(
		String canonicalId,
		TargetDomain domain,
		String matchedAlias,
		String displayRu,
		String displayEn) {

	public ResolvedTarget {
		Objects.requireNonNull(canonicalId, "canonicalId");
		domain = domain != null ? domain : TargetDomain.ANY;
		matchedAlias = matchedAlias != null ? matchedAlias : "";
		displayRu = displayRu != null && !displayRu.isBlank() ? displayRu : canonicalId;
		displayEn = displayEn != null && !displayEn.isBlank() ? displayEn : canonicalId;
	}

	public String displayName(boolean russian) {
		return russian ? displayRu : displayEn;
	}
}
