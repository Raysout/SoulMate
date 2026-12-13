package com.soulmate.ai.mind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.MemoryFact;
import com.soulmate.api.mind.MemoryFactQuery;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.mind.OwnerActivity;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class OwnerPreferenceMemory implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("owner_preferences");
	private static final int MAX_FOODS = 8;
	private static final int MAX_CANCELLED = 6;

	public enum OwnerRole {
		MINER, BUILDER, FARMER, EXPLORER, COMBATANT
	}

	private record Snapshot(
			Map<String, Integer> foodCounts,
			Map<String, Double> roleWeights,
			String preferredStance,
			List<String> cancelledTasks) {
	}

	private static final Codec<Snapshot> SNAPSHOT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("foods", Map.of()).forGetter(Snapshot::foodCounts),
			Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("roles", Map.of()).forGetter(Snapshot::roleWeights),
			Codec.STRING.optionalFieldOf("stance", CompanionStance.FOLLOW.serializedName()).forGetter(Snapshot::preferredStance),
			Codec.STRING.listOf().optionalFieldOf("cancelled", List.of()).forGetter(Snapshot::cancelledTasks)
	).apply(instance, Snapshot::new));

	public static final Codec<OwnerPreferenceMemory> CODEC =
			SNAPSHOT_CODEC.xmap(OwnerPreferenceMemory::fromSnapshot, OwnerPreferenceMemory::toSnapshot);

	public static final MemoryModuleType<OwnerPreferenceMemory> TYPE =
			MemoryModuleType.reactive(ID, OwnerPreferenceMemory::new, CODEC);

	private final Map<String, Integer> foodCounts = new LinkedHashMap<>();
	private final Map<OwnerRole, Double> roleWeights = new LinkedHashMap<>();
	private CompanionStance preferredStance = CompanionStance.FOLLOW;
	private final List<String> cancelledTasks = new ArrayList<>();
	private boolean dirty = false;

	public void observeOwnerMeal(String itemId) {
		if (itemId == null || itemId.isBlank()) {
			return;
		}
		String norm = itemId.trim().toLowerCase(Locale.ROOT);
		int next = foodCounts.getOrDefault(norm, 0) + 1;
		foodCounts.put(norm, Math.min(9999, next));
		if (foodCounts.size() > MAX_FOODS) {
			foodCounts.entrySet().stream()
					.min(Map.Entry.comparingByValue())
					.ifPresent(min -> foodCounts.remove(min.getKey()));
		}
		dirty = true;
	}

	public void observeOwnerActivity(OwnerActivity activity) {
		if (activity == null) {
			return;
		}
		OwnerRole role = switch (activity) {
			case CROUCHING -> OwnerRole.BUILDER;
			case LOW_HEALTH -> OwnerRole.COMBATANT;
			case MOVING, IN_WATER -> OwnerRole.EXPLORER;
			default -> null;
		};
		if (role != null) {
			observeRole(role, 0.15);
		}
	}

	public void observeRole(OwnerRole role, double weight) {
		if (role == null || weight <= 0.0) {
			return;
		}
		for (OwnerRole r : OwnerRole.values()) {
			double cur = roleWeights.getOrDefault(r, 0.0) * 0.96;
			if (r == role) {
				cur += weight;
			}
			roleWeights.put(r, Math.min(100.0, cur));
		}
		dirty = true;
	}

	public void observePreferredStance(CompanionStance stance) {
		if (stance != null && stance != preferredStance) {
			preferredStance = stance;
			dirty = true;
		}
	}

	public void observeCancelledTask(String taskId) {
		if (taskId == null || taskId.isBlank()) {
			return;
		}
		cancelledTasks.remove(taskId);
		cancelledTasks.add(taskId);
		while (cancelledTasks.size() > MAX_CANCELLED) {
			cancelledTasks.removeFirst();
		}
		dirty = true;
	}

	public Optional<String> favoriteFood() {
		return foodCounts.entrySet().stream()
				.max(Map.Entry.comparingByValue())
				.map(Map.Entry::getKey);
	}

	public List<String> topFoods(int limit) {
		if (foodCounts.isEmpty() || limit <= 0) {
			return List.of();
		}
		return foodCounts.entrySet().stream()
				.sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
				.limit(limit)
				.map(Map.Entry::getKey)
				.toList();
	}

	public Optional<OwnerRole> dominantRole() {
		return roleWeights.entrySet().stream()
				.filter(e -> e.getValue() >= 0.25)
				.max(Comparator.comparingDouble(Map.Entry::getValue))
				.map(Map.Entry::getKey);
	}

	public CompanionStance preferredStance() {
		return preferredStance;
	}

	public List<String> cancelledTasks() {
		return List.copyOf(cancelledTasks);
	}

	@Override
	public boolean consumeDirty() {
		boolean was = dirty;
		dirty = false;
		return was;
	}

	@Override
	public boolean isEmpty() {
		return foodCounts.isEmpty() && roleWeights.isEmpty() && cancelledTasks.isEmpty()
				&& preferredStance == CompanionStance.FOLLOW;
	}

	@Override
	public List<MemoryFact> exportFacts(MemoryFactQuery query) {
		List<MemoryFact> out = new ArrayList<>(3);
		favoriteFood().ifPresent(food ->
				out.add(new MemoryFact(ID, "owner_favorite_food", food, 0.80f, query.nowGameTime())));
		dominantRole().ifPresent(role ->
				out.add(new MemoryFact(ID, "owner_playstyle", role.name().toLowerCase(Locale.ROOT), 0.72f, query.nowGameTime())));
		if (preferredStance != CompanionStance.FOLLOW) {
			out.add(new MemoryFact(ID, "preferred_stance", preferredStance.serializedName(), 0.55f, query.nowGameTime()));
		}
		return out;
	}

	@Override
	public String describeForDialogue() {
		if (isEmpty()) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		favoriteFood().ifPresent(f -> sb.append("favFood=").append(f));
		dominantRole().ifPresent(r -> {
			if (sb.length() > 0) {
				sb.append(',');
			}
			sb.append("role=").append(r.name().toLowerCase(Locale.ROOT));
		});
		return sb.toString();
	}

	private Snapshot toSnapshot() {
		Map<String, Double> roles = new LinkedHashMap<>();
		for (var e : roleWeights.entrySet()) {
			if (e.getValue() > 0.01) {
				roles.put(e.getKey().name(), Math.round(e.getValue() * 1000.0) / 1000.0);
			}
		}
		return new Snapshot(Map.copyOf(foodCounts), roles, preferredStance.serializedName(), List.copyOf(cancelledTasks));
	}

	private static OwnerPreferenceMemory fromSnapshot(Snapshot snap) {
		OwnerPreferenceMemory mem = new OwnerPreferenceMemory();
		if (snap != null) {
			mem.foodCounts.putAll(snap.foodCounts());
			for (var e : snap.roleWeights().entrySet()) {
				try {
					mem.roleWeights.put(OwnerRole.valueOf(e.getKey()), e.getValue());
				} catch (IllegalArgumentException ignored) {
				}
			}
			mem.preferredStance = CompanionStance.fromName(snap.preferredStance());
			mem.cancelledTasks.addAll(snap.cancelledTasks());
		}
		mem.dirty = false;
		return mem;
	}
}
