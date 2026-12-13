package com.soulmate.ai.mind;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.MemoryStoreView;
import com.soulmate.api.mind.SpatialMemoryView;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Runtime container for pluggable {@link MemoryModule} instances.
 * <p>
 * Features:
 * <ul>
 *   <li>Lazy instantiation &amp; lazy decoding from saved JSON strings keyed by {@link Identifier}.</li>
 *   <li>Pass-through preservation of unknown module IDs (e.g. from temporarily uninstalled addons) so world saves never lose data or crash.</li>
 *   <li>Automatic dispatch of {@link MemoryModule#onMemoryEvent} and {@link MemoryModule#onDimensionChanged}.</li>
 *   <li>Respects {@link MemoryModuleType#persistAcrossRespawn()} when encoding on companion death.</li>
 * </ul>
 */
public final class MemoryStore implements MemoryStoreView {
	private static final Logger LOGGER = LoggerFactory.getLogger("soulmate/memory");
	private static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();
	private static final int MAX_REENTRANT_EVENTS = 64;

	private final Map<Identifier, Entry<?>> entries = new LinkedHashMap<>();
	private final Map<String, String> preservedRawData = new HashMap<>();
	private final Map<String, String> failedRawData = new HashMap<>();
	private final ArrayDeque<MemoryEvent> pendingEvents = new ArrayDeque<>();
	private boolean dispatchingEvent = false;
	private String activeDimension = SpatialMemoryView.DEFAULT_DIMENSION;

	private record Entry<T extends MemoryModule>(MemoryModuleType<T> type, T instance) {
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends MemoryModule> T get(MemoryModuleType<T> type) {
		Objects.requireNonNull(type, "type");
		Entry<?> existing = entries.get(type.id());
		if (existing != null) {
			return (T) existing.instance();
		}
		T created = decodeOrCreate(type);
		created.onDimensionChanged(activeDimension);
		entries.put(type.id(), new Entry<>(type, created));
		return created;
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends MemoryModule> Optional<T> peek(MemoryModuleType<T> type) {
		Objects.requireNonNull(type, "type");
		Entry<?> existing = entries.get(type.id());
		if (existing != null) {
			return Optional.of((T) existing.instance());
		}
		if (preservedRawData.containsKey(type.id().toString())) {
			return Optional.of(get(type));
		}
		return Optional.empty();
	}

	@Override
	public boolean has(MemoryModuleType<?> type) {
		if (type == null) {
			return false;
		}
		return entries.containsKey(type.id()) || preservedRawData.containsKey(type.id().toString());
	}

	@Override
	public void reset(MemoryModuleType<?> type) {
		if (type == null) {
			return;
		}
		entries.remove(type.id());
		String key = type.id().toString();
		preservedRawData.remove(key);
		failedRawData.remove(key);
	}

	public void initEager(Collection<MemoryModuleType<?>> registeredTypes) {
		if (registeredTypes == null || registeredTypes.isEmpty()) {
			return;
		}
		for (MemoryModuleType<?> type : registeredTypes) {
			if (type != null && type.eagerLoad()) {
				get(type);
			}
		}
	}

	public void onMemoryEvent(MemoryEvent event) {
		if (event == null || entries.isEmpty()) {
			return;
		}
		if (dispatchingEvent) {
			if (pendingEvents.size() < MAX_REENTRANT_EVENTS) {
				pendingEvents.addLast(event);
			}
			return;
		}
		dispatchingEvent = true;
		try {
			MemoryEvent current = event;
			int processed = 0;
			while (current != null && processed++ <= MAX_REENTRANT_EVENTS) {
				for (Entry<?> entry : List.copyOf(entries.values())) {
					entry.instance().onMemoryEvent(current);
				}
				current = pendingEvents.pollFirst();
			}
		} finally {
			pendingEvents.clear();
			dispatchingEvent = false;
		}
	}

	public void onDimensionChanged(String dimensionId) {
		String resolved = (dimensionId == null || dimensionId.isBlank())
				? SpatialMemoryView.DEFAULT_DIMENSION
				: dimensionId;
		if (resolved.equals(activeDimension)) {
			return;
		}
		activeDimension = resolved;
		for (Entry<?> entry : entries.values()) {
			entry.instance().onDimensionChanged(resolved);
		}
	}

	@Override
	public String compactSummary() {
		if (entries.isEmpty()) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (Entry<?> entry : entries.values()) {
			String part = entry.instance().describeForDialogue();
			if (part == null || part.isBlank()) {
				continue;
			}
			if (sb.length() > 0) {
				sb.append("; ");
			}
			sb.append(entry.type().id().getPath()).append('{').append(part).append('}');
		}
		return sb.toString();
	}

	/**
	 * Encodes all persistent live modules plus any untouched raw entries (unknown addons or unaccessed saved modules)
	 * into a compact {@code Identifier -> JSON} map ready for NBT and {@code CompanionRecord} persistence.
	 */
	public Map<String, String> encodeAll(boolean forRespawn) {
		if (entries.isEmpty() && preservedRawData.isEmpty() && failedRawData.isEmpty()) {
			return Map.of();
		}
		if (entries.isEmpty() && failedRawData.isEmpty()) {
			return Collections.unmodifiableMap(new LinkedHashMap<>(preservedRawData));
		}
		Map<String, String> out = new LinkedHashMap<>();
		if (!preservedRawData.isEmpty()) {
			out.putAll(preservedRawData);
		}
		if (!failedRawData.isEmpty()) {
			out.putAll(failedRawData);
		}
		for (Entry<?> entry : entries.values()) {
			String key = entry.type().id().toString();
			if (!entry.type().isPersistent()) {
				out.remove(key);
				continue;
			}
			if (forRespawn && !entry.type().persistAcrossRespawn()) {
				out.remove(key);
				continue;
			}
			if (entry.instance().isEmpty()) {
				// Preserve failed raw payload if decode failed so transient codec bugs never wipe saved data
				if (!failedRawData.containsKey(key)) {
					out.remove(key);
				}
				continue;
			}
			String encoded = encodeEntry(entry);
			if (encoded != null && !encoded.isBlank()) {
				out.put(key, encoded);
			} else if (!failedRawData.containsKey(key)) {
				out.remove(key);
			}
		}
		return out.isEmpty() ? Map.of() : Collections.unmodifiableMap(out);
	}

	public void loadEncoded(Map<String, String> rawData, Collection<MemoryModuleType<?>> registeredTypes) {
		entries.clear();
		preservedRawData.clear();
		failedRawData.clear();
		if (rawData != null && !rawData.isEmpty()) {
			for (var e : rawData.entrySet()) {
				if (e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null && !e.getValue().isBlank()) {
					preservedRawData.put(e.getKey(), e.getValue());
				}
			}
		}
		initEager(registeredTypes);
	}

	public void clear() {
		entries.clear();
		preservedRawData.clear();
		failedRawData.clear();
	}

	private <T extends MemoryModule> T decodeOrCreate(MemoryModuleType<T> type) {
		String key = type.id().toString();
		String raw = preservedRawData.remove(key);
		if (raw != null && type.codec() != null) {
			try {
				JsonElement parsedJson = JsonParser.parseString(raw);
				int storedVersion = 0;
				JsonElement payload = parsedJson;
				if (parsedJson.isJsonObject()) {
					JsonObject obj = parsedJson.getAsJsonObject();
					if (obj.size() == 2 && obj.has("v") && obj.has("d")
							&& obj.get("v").isJsonPrimitive() && obj.get("v").getAsJsonPrimitive().isNumber()) {
						storedVersion = obj.get("v").getAsInt();
						payload = obj.get("d");
					}
				}
				if (storedVersion < type.schemaVersion() && type.migrator() != null) {
					payload = type.migrator().apply(storedVersion, payload);
				}
				var parsed = type.codec().parse(JsonOps.INSTANCE, payload);
				Optional<T> decoded = parsed.result();
				if (decoded.isPresent()) {
					failedRawData.remove(key);
					return decoded.get();
				}
				failedRawData.put(key, raw);
				parsed.error().ifPresent(err -> LOGGER.error(
						"Failed to decode memory module '{}', preserving raw payload and falling back to fresh instance: {}",
						key, err.message()));
			} catch (Exception ex) {
				failedRawData.put(key, raw);
				LOGGER.error(
						"Corrupt JSON for memory module '{}', preserving raw payload and falling back to fresh instance: {}",
						key, ex.getMessage());
			}
		}
		return Objects.requireNonNull(type.factory().get(), "MemoryModuleType factory returned null for " + key);
	}

	private static <T extends MemoryModule> String encodeEntry(Entry<T> entry) {
		Codec<T> codec = entry.type().codec();
		if (codec == null) {
			return null;
		}
		var result = codec.encodeStart(JsonOps.INSTANCE, entry.instance());
		Optional<JsonElement> json = result.result();
		if (json.isPresent()) {
			JsonElement out = json.get();
			if (entry.type().schemaVersion() > 0) {
				JsonObject envelope = new JsonObject();
				envelope.addProperty("v", entry.type().schemaVersion());
				envelope.add("d", out);
				out = envelope;
			}
			return COMPACT_GSON.toJson(out);
		}
		result.error().ifPresent(err -> LOGGER.warn(
				"Failed to encode memory module '{}': {}", entry.type().id(), err.message()));
		return null;
	}
}
