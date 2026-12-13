package com.soulmate.ai.mind;

import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.MemoryConsolidationContext;
import com.soulmate.api.mind.MemoryConsolidator;
import net.minecraft.resources.Identifier;

import java.util.Locale;

public final class SocialPreferenceConsolidator implements MemoryConsolidator {
	public static final Identifier ID = SoulMateMod.id("consolidate_social");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int priority() {
		return 100;
	}

	@Override
	public void consolidate(MemoryConsolidationContext ctx) {
		long now = ctx.gameTime();
		OwnerPreferenceMemory prefs = ctx.memories().get(OwnerPreferenceMemory.TYPE);
		if (ctx.situation() != null && ctx.situation().ownerActivity() != null) {
			prefs.observeOwnerActivity(ctx.situation().ownerActivity());
		}

		RelationshipMemory rel = ctx.memories().get(RelationshipMemory.TYPE);
		RelationshipMemory.BondTier tier = rel.bondTier(ctx.mindState().trust());

		SemanticFactMemory facts = ctx.memories().get(SemanticFactMemory.TYPE);
		facts.putFact("bond_tier", tier.name().toLowerCase(Locale.ROOT), 0.85f, now);
		prefs.favoriteFood().ifPresent(food -> facts.putFact("owner_favorite_food", food, 0.82f, now));
		prefs.dominantRole().ifPresent(role ->
				facts.putFact("owner_playstyle", role.name().toLowerCase(Locale.ROOT), 0.74f, now));
	}
}
