package com.soulmate.ai.mind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.MemoryFact;
import com.soulmate.api.mind.MemoryFactQuery;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class SemanticFactMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("semantic_facts");
	public static final int MAX_FACTS = 48;

	public record FactEntry(String key, String value, float salience, long gameTime) {
		public FactEntry {
			key = key == null ? "" : key.trim().toLowerCase(Locale.ROOT);
			value = value == null ? "" : value.trim();
			salience = Math.max(0.0f, Math.min(1.0f, salience));
		}
	}

	private static final Codec<FactEntry> ENTRY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("k").forGetter(FactEntry::key),
			Codec.STRING.fieldOf("v").forGetter(FactEntry::value),
			Codec.FLOAT.optionalFieldOf("s", 0.5f).forGetter(FactEntry::salience),
			Codec.LONG.optionalFieldOf("t", 0L).forGetter(FactEntry::gameTime)
	).apply(instance, FactEntry::new));

	public static final Codec<SemanticFactMemory> CODEC =
			ENTRY_CODEC.listOf().xmap(SemanticFactMemory::fromList, SemanticFactMemory::toList);

	public static final MemoryModuleType<SemanticFactMemory> TYPE =
			MemoryModuleType.of(ID, SemanticFactMemory::new, CODEC);

	private final Map<String, FactEntry> facts = new LinkedHashMap<>();
	private boolean dirty = false;

	public void putFact(String rawKey, String value, float salience, long gameTime) {
		if (rawKey == null || rawKey.isBlank() || value == null || value.isBlank()) {
			return;
		}
		String key = rawKey.trim().toLowerCase(Locale.ROOT);
		FactEntry prev = facts.get(key);
		if (prev != null && prev.value().equals(value.trim()) && Math.abs(prev.salience() - salience) < 0.02f) {
			return;
		}
		if (!facts.containsKey(key) && facts.size() >= MAX_FACTS) {
			facts.values().stream()
					.min(Comparator.comparingDouble(FactEntry::salience)
							.thenComparingLong(FactEntry::gameTime))
					.ifPresent(evict -> facts.remove(evict.key()));
		}
		facts.put(key, new FactEntry(key, value, salience, gameTime));
		dirty = true;
	}

	public Optional<FactEntry> getFact(String rawKey) {
		if (rawKey == null || rawKey.isBlank()) {
			return Optional.empty();
		}
		return Optional.ofNullable(facts.get(rawKey.trim().toLowerCase(Locale.ROOT)));
	}

	public boolean removeFact(String rawKey) {
		if (rawKey == null || rawKey.isBlank()) {
			return false;
		}
		if (facts.remove(rawKey.trim().toLowerCase(Locale.ROOT)) != null) {
			dirty = true;
			return true;
		}
		return false;
	}

	public int size() {
		return facts.size();
	}

	@Override
	public boolean consumeDirty() {
		boolean was = dirty;
		dirty = false;
		return was;
	}

	@Override
	public boolean isEmpty() {
		return facts.isEmpty();
	}

	@Override
	public List<MemoryFact> exportFacts(MemoryFactQuery query) {
		if (facts.isEmpty()) {
			return List.of();
		}
		List<MemoryFact> out = new ArrayList<>(facts.size());
		for (FactEntry e : facts.values()) {
			out.add(new MemoryFact(ID, e.key(), e.value(), e.salience(), e.gameTime()));
		}
		return out;
	}

	@Override
	public String describeForDialogue() {
		return facts.isEmpty() ? "" : "facts=" + facts.size();
	}

	private List<FactEntry> toList() {
		return List.copyOf(facts.values());
	}

	private static SemanticFactMemory fromList(List<FactEntry> list) {
		SemanticFactMemory mem = new SemanticFactMemory();
		if (list != null) {
			for (FactEntry e : list) {
				if (e != null && !e.key().isBlank() && mem.facts.size() < MAX_FACTS) {
					mem.facts.put(e.key(), e);
				}
			}
		}
		mem.dirty = false;
		return mem;
	}
}
