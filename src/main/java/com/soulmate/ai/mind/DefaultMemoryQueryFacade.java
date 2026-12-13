package com.soulmate.ai.mind;

import com.soulmate.api.mind.LongTermMemoryView;
import com.soulmate.api.mind.MemoryFact;
import com.soulmate.api.mind.MemoryFactQuery;
import com.soulmate.api.mind.MemoryQueryFacade;
import com.soulmate.api.mind.MindState;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

public final class DefaultMemoryQueryFacade implements MemoryQueryFacade {
	private final MemoryStore store;
	private final LongTermMemoryView longTerm;
	private final Supplier<MindState> mindStateSupplier;

	public DefaultMemoryQueryFacade(
			MemoryStore store, LongTermMemoryView longTerm, Supplier<MindState> mindStateSupplier) {
		this.store = store;
		this.longTerm = longTerm;
		this.mindStateSupplier = mindStateSupplier;
	}

	@Override
	public List<MemoryFact> topFacts(MemoryFactQuery query) {
		return store.exportAllFacts(query);
	}

	@Override
	public Optional<String> favoriteOwnerFood() {
		Optional<String> fromPrefs = store.peek(OwnerPreferenceMemory.TYPE)
				.flatMap(OwnerPreferenceMemory::favoriteFood);
		return fromPrefs.isPresent() ? fromPrefs : longTerm.favoredFoodId();
	}

	@Override
	public List<String> topOwnerFoods(int limit) {
		List<String> fromPrefs = store.peek(OwnerPreferenceMemory.TYPE)
				.map(p -> p.topFoods(limit))
				.orElse(List.of());
		if (!fromPrefs.isEmpty()) {
			return fromPrefs;
		}
		return longTerm.favoredFoodId().map(List::of).orElse(List.of());
	}

	@Override
	public String bondTierName() {
		float trust = mindStateSupplier.get().trust();
		return store.peek(RelationshipMemory.TYPE)
				.map(r -> r.bondTier(trust).name())
				.orElseGet(() -> RelationshipMemory.BondTier.fromScore(trust * 0.75f).name());
	}

	@Override
	public String describeForDialogue() {
		return store.compactSummary();
	}
}
