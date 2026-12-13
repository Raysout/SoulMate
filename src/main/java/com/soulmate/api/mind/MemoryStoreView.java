package com.soulmate.api.mind;

import java.util.List;
import java.util.Optional;

/**
 * Type-safe container for pluggable {@link MemoryModule} instances owned by a companion.
 * <p>
 * Usage from any task, impulse, sensor, mechanic, or third-party addon:
 * <pre>{@code
 * MyMemory mem = ctx.companion().mind().memories().get(MyMemory.TYPE);
 * }</pre>
 */
public interface MemoryStoreView {
	/**
	 * Returns the live instance for {@code type}, lazily decoding saved NBT data or creating a fresh instance if absent.
	 */
	<T extends MemoryModule> T get(MemoryModuleType<T> type);

	/**
	 * Returns the module if already instantiated (or decodable from saved data) without creating an empty instance.
	 */
	<T extends MemoryModule> Optional<T> peek(MemoryModuleType<T> type);

	/**
	 * Returns {@code true} if data or a live instance currently exists for {@code type}.
	 */
	boolean has(MemoryModuleType<?> type);

	/**
	 * Clears and removes any live/persisted state for {@code type}.
	 */
	void reset(MemoryModuleType<?> type);

	/**
	 * Compact summary of all active pluggable modules for debug telemetry and Stage 8 dialogue prompts.
	 */
	String compactSummary();

	default List<MemoryFact> exportAllFacts(MemoryFactQuery query) {
		return List.of();
	}
}
