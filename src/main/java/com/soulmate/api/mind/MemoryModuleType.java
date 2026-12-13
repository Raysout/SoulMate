package com.soulmate.api.mind;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * Typed descriptor for a pluggable {@link MemoryModule} registered in {@code MemoryModuleRegistry}.
 *
 * @param id                   Unique namespaced identifier (also used as the NBT persistence key)
 * @param factory              Factory creating a fresh empty module instance
 * @param codec                Optional DFU codec for persistent NBT &amp; respawn storage ({@code null} = RAM-only)
 * @param persistAcrossRespawn Whether persisted data survives companion death/respawn
 * @param eagerLoad            If {@code true}, the module is instantiated automatically on companion load so its
 *                             {@link MemoryModule#onMemoryEvent} / {@link MemoryModule#onDimensionChanged} hooks run immediately
 */
public record MemoryModuleType<T extends MemoryModule>(
		Identifier id,
		Supplier<T> factory,
		Codec<T> codec,
		boolean persistAcrossRespawn,
		boolean eagerLoad,
		int schemaVersion,
		BiFunction<Integer, JsonElement, JsonElement> migrator) {

	public MemoryModuleType {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(factory, "factory");
		if (schemaVersion < 0) {
			throw new IllegalArgumentException("schemaVersion must be >= 0");
		}
	}

	public MemoryModuleType(
			Identifier id,
			Supplier<T> factory,
			Codec<T> codec,
			boolean persistAcrossRespawn,
			boolean eagerLoad) {
		this(id, factory, codec, persistAcrossRespawn, eagerLoad, 0, null);
	}

	public MemoryModuleType<T> withSchemaVersion(
			int version, BiFunction<Integer, JsonElement, JsonElement> schemaMigrator) {
		return new MemoryModuleType<>(id, factory, codec, persistAcrossRespawn, eagerLoad, version, schemaMigrator);
	}

	/**
	 * Standard persistent memory module: lazily instantiated on first access and persisted across world reloads and respawns.
	 */
	public static <T extends MemoryModule> MemoryModuleType<T> of(
			Identifier id, Supplier<T> factory, Codec<T> codec) {
		Objects.requireNonNull(codec, "codec");
		return new MemoryModuleType<>(id, factory, codec, true, false);
	}

	/**
	 * Reactive persistent memory module: eagerly instantiated on companion load so it automatically receives
	 * {@link MemoryModule#onMemoryEvent} and {@link MemoryModule#onDimensionChanged} callbacks.
	 */
	public static <T extends MemoryModule> MemoryModuleType<T> reactive(
			Identifier id, Supplier<T> factory, Codec<T> codec) {
		Objects.requireNonNull(codec, "codec");
		return new MemoryModuleType<>(id, factory, codec, true, true);
	}

	/**
	 * Ephemeral session-only memory module (RAM-only, cleared on reload/respawn, zero NBT overhead).
	 */
	public static <T extends MemoryModule> MemoryModuleType<T> ephemeral(
			Identifier id, Supplier<T> factory) {
		return new MemoryModuleType<>(id, factory, null, false, false);
	}

	public boolean isPersistent() {
		return codec != null;
	}
}
