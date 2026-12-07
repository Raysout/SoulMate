package com.soulmate.api.mind;

/**
 * Pluggable cognitive memory module stored inside {@link MemoryStoreView}.
 * <p>
 * Both SoulMate's built-in memory mechanics and third-party addons can add new persistent or session-only
 * memories simply by implementing this interface, creating a {@link MemoryModuleType}, and registering it via
 * {@link com.soulmate.api.SoulMateRegistries#registerMemoryModule(MemoryModuleType)} — with zero edits to
 * {@code CompanionEntity}, {@code CompanionRecord}, or NBT serialization code.
 */
public interface MemoryModule {
	/**
	 * Optional reactive hook invoked whenever an episodic {@link MemoryEvent} is recorded for this companion.
	 * Use {@link MemoryModuleType#reactive} if this module should receive events before its first explicit {@code get(...)}.
	 */
	default void onMemoryEvent(MemoryEvent event) {
	}

	/**
	 * Optional hook invoked when the companion enters or switches to a dimension (e.g., {@code minecraft:the_nether}).
	 */
	default void onDimensionChanged(String dimensionId) {
	}

	/**
	 * Returns {@code true} if this module currently holds no meaningful state and can be omitted from saved NBT.
	 */
	default boolean isEmpty() {
		return false;
	}

	/**
	 * Compact human/LLM-readable summary automatically surfaced in {@code /companion debug} and
	 * {@code describeStateForDialogue()}. Return blank to omit.
	 */
	default String describeForDialogue() {
		return "";
	}
}
