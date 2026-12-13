package com.soulmate.network;

import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.api.mind.MemoryFact;
import com.soulmate.api.mind.MemoryFactQuery;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.ui.CompanionUiDataProvider;
import com.soulmate.core.component.CompanionInventoryContainer;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Live server-to-client snapshot powering the Main Menu, Radial Orders Wheel, and Compact HUD Widget.
 * Includes extensible {@code extraSections} populated from {@code CompanionDataSectionRegistry}.
 */
public record CompanionUiSnapshot(
		int entityId,
		ProfileComponent profile,
		float health,
		float maxHealth,
		int foodLevel,
		float mood,
		float trust,
		String bondTier,
		String stanceName,
		String activeSummary,
		float activeProgress,
		int inventoryItemCount,
		String homeSummary,
		String favoriteFood,
		int chestsCount,
		int dangerZonesCount,
		int milestonesCount,
		String personalitySummary,
		List<String> waypoints,
		List<String> topFacts,
		List<String> equippedItems,
		List<String> bagPreviewItems,
		Map<Identifier, String> extraSections) {

	public static final StreamCodec<RegistryFriendlyByteBuf, CompanionUiSnapshot> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public CompanionUiSnapshot decode(RegistryFriendlyByteBuf buf) {
			int entityId = buf.readVarInt();
			ProfileComponent profile = ProfileComponent.STREAM_CODEC.decode(buf);
			float health = buf.readFloat();
			float maxHealth = buf.readFloat();
			int foodLevel = buf.readVarInt();
			float mood = buf.readFloat();
			float trust = buf.readFloat();
			String bondTier = buf.readUtf(32);
			String stanceName = buf.readUtf(32);
			String activeSummary = buf.readUtf(128);
			float activeProgress = buf.readFloat();
			int invCount = buf.readVarInt();
			String homeSummary = buf.readUtf(64);
			String favFood = buf.readUtf(64);
			int chests = buf.readVarInt();
			int dangers = buf.readVarInt();
			int milestones = buf.readVarInt();
			String personality = buf.readUtf(128);
			List<String> waypoints = readStringList(buf, 16, 80);
			List<String> topFacts = readStringList(buf, 24, 128);
			List<String> equipped = readStringList(buf, 6, 96);
			List<String> bag = readStringList(buf, 26, 96);
			int extraSize = Math.min(16, Math.max(0, buf.readVarInt()));
			Map<Identifier, String> extras = new LinkedHashMap<>(extraSize);
			for (int i = 0; i < extraSize; i++) {
				Identifier id = Identifier.STREAM_CODEC.decode(buf);
				String val = buf.readUtf(512);
				extras.put(id, val);
			}
			return new CompanionUiSnapshot(
					entityId, profile, health, maxHealth, foodLevel, mood, trust, bondTier,
					stanceName, activeSummary, activeProgress, invCount, homeSummary, favFood,
					chests, dangers, milestones, personality, waypoints, topFacts, equipped, bag, Map.copyOf(extras));
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, CompanionUiSnapshot s) {
			buf.writeVarInt(s.entityId);
			ProfileComponent.STREAM_CODEC.encode(buf, s.profile);
			buf.writeFloat(s.health);
			buf.writeFloat(s.maxHealth);
			buf.writeVarInt(s.foodLevel);
			buf.writeFloat(s.mood);
			buf.writeFloat(s.trust);
			buf.writeUtf(clamp(s.bondTier, 32), 32);
			buf.writeUtf(clamp(s.stanceName, 32), 32);
			buf.writeUtf(clamp(s.activeSummary, 128), 128);
			buf.writeFloat(s.activeProgress);
			buf.writeVarInt(s.inventoryItemCount);
			buf.writeUtf(clamp(s.homeSummary, 64), 64);
			buf.writeUtf(clamp(s.favoriteFood, 64), 64);
			buf.writeVarInt(s.chestsCount);
			buf.writeVarInt(s.dangerZonesCount);
			buf.writeVarInt(s.milestonesCount);
			buf.writeUtf(clamp(s.personalitySummary, 128), 128);
			writeStringList(buf, s.waypoints, 16, 80);
			writeStringList(buf, s.topFacts, 24, 128);
			writeStringList(buf, s.equippedItems, 6, 96);
			writeStringList(buf, s.bagPreviewItems, 26, 96);
			int extraCount = Math.min(16, s.extraSections.size());
			buf.writeVarInt(extraCount);
			int written = 0;
			for (var e : s.extraSections.entrySet()) {
				if (written++ >= extraCount) {
					break;
				}
				Identifier.STREAM_CODEC.encode(buf, e.getKey());
				buf.writeUtf(clamp(e.getValue(), 512), 512);
			}
		}
	};

	public static CompanionUiSnapshot capture(CompanionEntity companion) {
		long now = companion.level().getGameTime();
		MindState mind = companion.mindState().snapshot();
		var brain = companion.brain();
		var query = brain.memoryQuery();
		String activeSummary = companion.requestQueue().activeRequest()
				.map(r -> "Ask: " + r.instance().requestId().getPath())
				.orElseGet(() -> companion.taskQueue().activeTask()
						.map(t -> t.taskId().getPath())
						.orElse(companion.taskQueue().lastStatusMessage()));
		float progress = companion.taskQueue().activeTask().isPresent() ? 0.5f : 0.0f;

		String home = brain.spatialMemory().homeAnchor()
				.map(p -> p.x() + ", " + p.y() + ", " + p.z())
				.orElse("");
		String favFood = query.favoriteOwnerFood().orElse("");
		int chests = brain.spatialMemory().rememberedChests().size();
		int dangers = brain.spatialMemory().activeDangerZones(now).size();
		int milestones = brain.longTermMemory().milestones().size();

		PersonalityProfile p = brain.personality();
		String personality = formatPersonalityTraits(p);

		List<String> waypoints = new ArrayList<>();
		brain.memoryStore().peek(WaypointMemory.TYPE).ifPresent(wm -> {
			for (WaypointMemory.Waypoint wp : wm.allInActiveDimension().values()) {
				waypoints.add(wp.name() + "|" + wp.pos().x() + "," + wp.pos().y() + "," + wp.pos().z());
			}
		});

		List<String> facts = new ArrayList<>();
		for (MemoryFact f : query.topFacts(MemoryFactQuery.top(12, now))) {
			facts.add(f.key() + "=" + f.value());
		}

		List<String> equipped = new ArrayList<>(CompanionInventoryContainer.EQUIP_SLOTS);
		for (EquipmentSlot slot : CompanionInventoryContainer.EQUIPMENT_ORDER) {
			equipped.add(encodeSlotPreview(companion.getItemBySlot(slot)));
		}

		List<String> bag = new ArrayList<>(InventoryComponent.SIZE);
		int totalItems = 0;
		for (int i = 0; i < InventoryComponent.SIZE; i++) {
			ItemStack st = companion.inventory().getSlot(i);
			totalItems += st.getCount();
			bag.add(encodeSlotPreview(st));
		}
		totalItems += companion.getMainHandItem().getCount();

		Map<Identifier, String> extras = new LinkedHashMap<>();
		for (CompanionUiDataProvider provider : SoulMateRegistriesImpl.instance().uiDataProviders().all()) {
			try {
				String val = provider.extractor().apply(companion.asView());
				if (val != null && !val.isBlank()) {
					extras.put(provider.id(), val);
				}
			} catch (Exception ignored) {
			}
		}

		return new CompanionUiSnapshot(
				companion.getId(),
				companion.profile(),
				companion.getHealth(),
				companion.getMaxHealth(),
				companion.vitals().snapshot().foodLevel(),
				mind.mood(),
				mind.trust(),
				query.bondTierName(),
				companion.stance().serializedName(),
				activeSummary != null ? activeSummary : "",
				progress,
				totalItems,
				home,
				favFood,
				chests,
				dangers,
				milestones,
				personality,
				List.copyOf(waypoints),
				List.copyOf(facts),
				List.copyOf(equipped),
				List.copyOf(bag),
				Map.copyOf(extras));
	}

	private static String encodeSlotPreview(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return "";
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id + "|" + stack.getCount() + "|" + (ItemPolicy.isPersonalGift(stack) ? "1" : "0");
	}

	private static String formatPersonalityTraits(PersonalityProfile p) {
		List<String> traits = new ArrayList<>(3);
		if (p.bravery() >= 1.05f) {
			traits.add("brave");
		}
		if (p.carefulness() >= 1.05f) {
			traits.add("careful");
		}
		if (p.sociability() >= 1.05f) {
			traits.add("sociable");
		}
		if (p.curiosity() >= 1.05f) {
			traits.add("curious");
		}
		if (p.playfulness() >= 1.05f) {
			traits.add("playful");
		}
		if (traits.isEmpty()) {
			traits.add("balanced");
		}
		return String.join(",", traits.subList(0, Math.min(3, traits.size())));
	}

	private static List<String> readStringList(RegistryFriendlyByteBuf buf, int maxEntries, int maxLen) {
		int size = Math.min(maxEntries, Math.max(0, buf.readVarInt()));
		List<String> out = new ArrayList<>(size);
		for (int i = 0; i < size; i++) {
			out.add(buf.readUtf(maxLen));
		}
		return List.copyOf(out);
	}

	private static void writeStringList(RegistryFriendlyByteBuf buf, List<String> list, int maxEntries, int maxLen) {
		int size = Math.min(maxEntries, list.size());
		buf.writeVarInt(size);
		for (int i = 0; i < size; i++) {
			buf.writeUtf(clamp(list.get(i), maxLen), maxLen);
		}
	}

	private static String clamp(String s, int maxLen) {
		if (s == null) {
			return "";
		}
		return s.length() <= maxLen ? s : s.substring(0, maxLen);
	}

	public static String shortItemName(String itemId) {
		if (itemId == null || itemId.isBlank()) {
			return "";
		}
		int colon = itemId.indexOf(':');
		String raw = colon >= 0 ? itemId.substring(colon + 1) : itemId;
		return raw.replace('_', ' ').toLowerCase(Locale.ROOT);
	}
}
