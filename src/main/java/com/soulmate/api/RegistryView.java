package com.soulmate.api;

import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Read-only view over a SoulMate namespace-ID registry exposed via {@link SoulMateApi#registries()}.
 */
public interface RegistryView<T> {
	Optional<T> get(Identifier id);

	Collection<T> all();

	int size();

	default boolean contains(Identifier id) {
		return get(id).isPresent();
	}

	static <T> RegistryView<T> of(Function<Identifier, Optional<T>> lookup, Supplier<Collection<T>> allSupplier) {
		return new RegistryView<>() {
			@Override
			public Optional<T> get(Identifier id) {
				return id != null ? lookup.apply(id) : Optional.empty();
			}

			@Override
			public Collection<T> all() {
				Collection<T> items = allSupplier.get();
				return items != null ? List.copyOf(items) : List.of();
			}

			@Override
			public int size() {
				Collection<T> items = allSupplier.get();
				return items != null ? items.size() : 0;
			}
		};
	}

	static <T> RegistryView<T> empty() {
		return of(id -> Optional.empty(), List::of);
	}
}
