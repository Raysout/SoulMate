package com.soulmate.ai.mind.progression;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.progression.BranchProgressSnapshot;
import com.soulmate.api.mind.progression.LearningMoment;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.api.mind.progression.ObservationEvent;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.registry.LifeBranchRegistry;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Brain v3 persistent memory module tracking zero-start observational and practice progression
 * across all registered {@link LifeBranchDefinition}s.
 */
public final class BranchProgressionMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("branch_progression");

	public static final Codec<BranchProgressionMemory> CODEC = Codec.STRING.xmap(
			BranchProgressionMemory::decode, BranchProgressionMemory::encode);

	public static String encode(BranchProgressionMemory module) {
		JsonObject root = new JsonObject();
		root.addProperty("schema", 1);
		JsonObject branches = new JsonObject();
		for (var entry : module.entries.entrySet()) {
			BranchEntry be = entry.getValue();
			JsonObject obj = new JsonObject();
			obj.addProperty("level", be.level);
			obj.addProperty("xp", be.xp);
			obj.addProperty("observed", be.observedCount);
			obj.addProperty("practiced", be.practicedCount);
			branches.add(entry.getKey().toString(), obj);
		}
		root.add("branches", branches);
		return root.toString();
	}

	public static BranchProgressionMemory decode(String encoded) {
		BranchProgressionMemory m = new BranchProgressionMemory();
		if (encoded == null || encoded.isBlank()) {
			return m;
		}
		try {
			JsonElement parsed = JsonParser.parseString(encoded);
			if (parsed == null || !parsed.isJsonObject()) {
				return m;
			}
			JsonObject root = parsed.getAsJsonObject();
			if (root.has("branches") && root.get("branches").isJsonObject()) {
				JsonObject branches = root.getAsJsonObject("branches");
				for (String key : branches.keySet()) {
					Identifier id = Identifier.tryParse(key);
					if (id == null || !branches.get(key).isJsonObject()) {
						continue;
					}
					JsonObject obj = branches.getAsJsonObject(key);
					int level = obj.has("level") ? Math.max(0, obj.get("level").getAsInt()) : 0;
					float xp = obj.has("xp") ? Math.max(0.0f, obj.get("xp").getAsFloat()) : 0.0f;
					int obs = obj.has("observed") ? Math.max(0, obj.get("observed").getAsInt()) : 0;
					int prac = obj.has("practiced") ? Math.max(0, obj.get("practiced").getAsInt()) : 0;
					m.entries.put(id, new BranchEntry(level, xp, obs, prac));
				}
			}
		} catch (Exception ignored) {
			// Corrupted legacy payload -> return fresh progression state
		}
		return m;
	}

	public static final MemoryModuleType<BranchProgressionMemory> TYPE =
			MemoryModuleType.of(ID, BranchProgressionMemory::new, CODEC);

	private static final class BranchEntry {
		int level;
		float xp;
		int observedCount;
		int practicedCount;

		BranchEntry(int level, float xp, int observedCount, int practicedCount) {
			this.level = level;
			this.xp = xp;
			this.observedCount = observedCount;
			this.practicedCount = practicedCount;
		}
	}

	private final Map<Identifier, BranchEntry> entries = new LinkedHashMap<>();
	private final OwnerEngagementTracker engagementTracker = new OwnerEngagementTracker();
	private boolean dirty = false;
	private LearningMoment lastLearningMoment;
	private Identifier activeProactiveBranch;
	private long activeProactiveUntilTick = Long.MIN_VALUE;

	public OwnerEngagementTracker engagementTracker() {
		return engagementTracker;
	}

	public void markActiveProactiveBranch(Identifier branchId, long untilTick) {
		this.activeProactiveBranch = branchId;
		this.activeProactiveUntilTick = untilTick;
	}

	public Optional<Identifier> activeProactiveBranch(long gameTime) {
		if (activeProactiveBranch != null && gameTime <= activeProactiveUntilTick) {
			return Optional.of(activeProactiveBranch);
		}
		return Optional.empty();
	}

	public Optional<LearningMoment> recordObservation(ObservationEvent event) {
		return recordObservation(event, SoulMateConfig.current().progressionAndCoop());
	}

	public Optional<LearningMoment> recordObservation(
			ObservationEvent event,
			SoulMateConfig.ProgressionAndCoopConfig cfg) {
		if (event == null || event.baseXp() <= 0.0f) {
			return Optional.empty();
		}
		LifeBranchDefinition def = resolveDefinition(event.branchId());
		BranchEntry entry = entries.computeIfAbsent(event.branchId(), k -> new BranchEntry(0, 0.0f, 0, 0));

		double mult = event.fromPractice() ? cfg.practiceXpMultiplier() : cfg.observationalXpMultiplier();
		if (mult <= 0.0) {
			return Optional.empty();
		}
		float gained = (float) (event.baseXp() * mult);
		if (event.fromPractice()) {
			entry.practicedCount++;
		} else {
			entry.observedCount++;
		}

		if (entry.level >= def.maxLevel()) {
			entry.xp = 0.0f;
			dirty = true;
			return Optional.empty();
		}

		entry.xp += gained;
		int prevLevel = entry.level;
		while (entry.level < def.maxLevel()) {
			float needed = def.xpRequiredForNext(entry.level);
			if (needed <= 0.0f || entry.xp < needed) {
				break;
			}
			entry.xp -= needed;
			entry.level++;
		}
		if (entry.level >= def.maxLevel()) {
			entry.xp = 0.0f;
		}
		dirty = true;

		if (entry.level > prevLevel) {
			LearningMoment moment = new LearningMoment(
					event.branchId(), entry.level, !event.fromPractice(), event.gameTime());
			this.lastLearningMoment = moment;
			return Optional.of(moment);
		}
		return Optional.empty();
	}

	public int rawLevel(Identifier branchId) {
		BranchEntry e = entries.get(branchId);
		return e != null ? e.level : 0;
	}

	public int effectiveLevel(Identifier branchId) {
		int raw = rawLevel(branchId);
		if (!SoulMateConfig.current().progressionAndCoop().zeroStartProgressionEnabled()) {
			return Math.max(1, raw);
		}
		return raw;
	}

	public boolean isUnlocked(Identifier branchId) {
		return effectiveLevel(branchId) >= 1;
	}

	public Optional<LearningMoment> lastLearningMoment() {
		return Optional.ofNullable(lastLearningMoment);
	}

	public BranchProgressSnapshot snapshotOf(Identifier branchId) {
		LifeBranchDefinition def = resolveDefinition(branchId);
		BranchEntry e = entries.get(branchId);
		int rawLevel = e != null ? e.level : 0;
		int effLevel = effectiveLevel(branchId);
		float xp = e != null ? e.xp : 0.0f;
		float needed = def.xpRequiredForNext(rawLevel);
		return new BranchProgressSnapshot(branchId, effLevel, xp, needed, effLevel >= 1);
	}

	public List<BranchProgressSnapshot> allSnapshots() {
		List<LifeBranchDefinition> defs = orderedDefinitions();
		List<BranchProgressSnapshot> out = new ArrayList<>(defs.size());
		for (LifeBranchDefinition def : defs) {
			out.add(snapshotOf(def.id()));
		}
		return List.copyOf(out);
	}

	private static List<LifeBranchDefinition> orderedDefinitions() {
		List<LifeBranchDefinition> reg = SoulMateRegistriesImpl.instance().lifeBranches().allOrdered();
		return reg.isEmpty() ? LifeBranchRegistry.builtinDefaults() : reg;
	}

	private static LifeBranchDefinition resolveDefinition(Identifier branchId) {
		return SoulMateRegistriesImpl.instance().lifeBranches().get(branchId)
				.orElseGet(() -> LifeBranchRegistry.builtinDefaults().stream()
						.filter(d -> d.id().equals(branchId))
						.findFirst()
						.orElse(new LifeBranchDefinition(branchId, "minecraft:book", 5, 40, 1.5, 100, List.of())));
	}

	@Override
	public boolean consumeDirty() {
		boolean was = dirty;
		dirty = false;
		return was;
	}

	@Override
	public boolean isEmpty() {
		return entries.isEmpty();
	}

	@Override
	public String describeForDialogue() {
		List<String> lines = new ArrayList<>();
		for (BranchProgressSnapshot s : allSnapshots()) {
			if (s.level() > 0) {
				lines.add(s.branchId().getPath() + ":Lv" + s.level());
			}
		}
		if (lines.isEmpty()) {
			return "Learned branches: none yet (observing owner)";
		}
		return "Learned branches: " + String.join(", ", lines);
	}
}
