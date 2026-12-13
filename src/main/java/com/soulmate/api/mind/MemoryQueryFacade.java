package com.soulmate.api.mind;

import java.util.List;
import java.util.Optional;

public interface MemoryQueryFacade {
	MemoryQueryFacade EMPTY = new MemoryQueryFacade() {
		@Override
		public List<MemoryFact> topFacts(MemoryFactQuery query) {
			return List.of();
		}

		@Override
		public Optional<String> favoriteOwnerFood() {
			return Optional.empty();
		}

		@Override
		public List<String> topOwnerFoods(int limit) {
			return List.of();
		}

		@Override
		public String bondTierName() {
			return "STRANGER";
		}

		@Override
		public String describeForDialogue() {
			return "";
		}
	};

	List<MemoryFact> topFacts(MemoryFactQuery query);

	Optional<String> favoriteOwnerFood();

	List<String> topOwnerFoods(int limit);

	String bondTierName();

	String describeForDialogue();
}
