package com.soulmate.core.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.ai.mind.LongTermMemory;
import com.soulmate.ai.mind.SpatialMemory;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.ChestCategory;
import com.soulmate.api.mind.ChestRecord;
import com.soulmate.api.mind.DangerZone;
import com.soulmate.api.mind.LongTermStats;
import com.soulmate.api.mind.MilestoneRecord;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.SpatialMemoryView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mojang DFU codecs for persisting Brain v2 / Memory v2 cognitive state ({@link PersonalityProfile},
 * dimension-aware {@link SpatialMemory}, and {@link LongTermMemory}) inside entity NBT and
 * {@link com.soulmate.core.state.CompanionRecord} without polluting {@code com.soulmate.api}.
 */
public final class BrainMemoryCodecs {
	public static final Codec<BlockPos3i> BLOCK_POS_3I_CODEC = BlockPos.CODEC.xmap(
			p -> new BlockPos3i(p.getX(), p.getY(), p.getZ()),
			p -> new BlockPos(p.x(), p.y(), p.z()));

	public static final Codec<PersonalityProfile> PERSONALITY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.FLOAT.optionalFieldOf("curiosity", 1.0f).forGetter(PersonalityProfile::curiosity),
			Codec.FLOAT.optionalFieldOf("bravery", 1.0f).forGetter(PersonalityProfile::bravery),
			Codec.FLOAT.optionalFieldOf("sociability", 1.0f).forGetter(PersonalityProfile::sociability),
			Codec.FLOAT.optionalFieldOf("playfulness", 1.0f).forGetter(PersonalityProfile::playfulness),
			Codec.FLOAT.optionalFieldOf("carefulness", 1.0f).forGetter(PersonalityProfile::carefulness)
	).apply(instance, PersonalityProfile::new));

	private static final Codec<Map<String, BlockPos3i>> RAW_ANCHOR_MAP_CODEC =
			Codec.unboundedMap(Codec.STRING, BLOCK_POS_3I_CODEC);

	private static final Codec<Map<String, List<BlockPos3i>>> RESOURCE_MAP_CODEC =
			Codec.unboundedMap(Codec.STRING, BLOCK_POS_3I_CODEC.listOf());

	private static final Codec<ChestRecord> CHEST_RECORD_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BLOCK_POS_3I_CODEC.fieldOf("pos").forGetter(ChestRecord::pos),
			Codec.STRING.listOf().optionalFieldOf("categories", List.of()).forGetter(BrainMemoryCodecs::encodeCategories),
			Codec.LONG.optionalFieldOf("inspected", 0L).forGetter(ChestRecord::lastInspectedTick)
	).apply(instance, BrainMemoryCodecs::decodeChestRecord));

	private static final Codec<DangerZone> DANGER_ZONE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BLOCK_POS_3I_CODEC.fieldOf("pos").forGetter(DangerZone::pos),
			Codec.STRING.optionalFieldOf("reason", "").forGetter(DangerZone::reason),
			Codec.FLOAT.optionalFieldOf("severity", 1.0f).forGetter(DangerZone::severity),
			Codec.LONG.optionalFieldOf("expires", 0L).forGetter(DangerZone::expiresAtTick)
	).apply(instance, DangerZone::new));

	private static final Codec<DimensionSnapshot> DIMENSION_SNAPSHOT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			RAW_ANCHOR_MAP_CODEC.optionalFieldOf("anchors", Map.of()).forGetter(DimensionSnapshot::encodeAnchors),
			RESOURCE_MAP_CODEC.optionalFieldOf("resources", Map.of()).forGetter(DimensionSnapshot::resources),
			CHEST_RECORD_CODEC.listOf().optionalFieldOf("chests", List.of()).forGetter(DimensionSnapshot::chests),
			DANGER_ZONE_CODEC.listOf().optionalFieldOf("dangers", List.of()).forGetter(DimensionSnapshot::dangerZones)
	).apply(instance, DimensionSnapshot::decode));

	public static final Codec<SpatialSnapshot> SPATIAL_SNAPSHOT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, DIMENSION_SNAPSHOT_CODEC)
					.optionalFieldOf("dimensions", Map.of()).forGetter(SpatialSnapshot::dimensions),
			// Backward-compatible legacy flat fields (v2.3 saves migrate transparently into overworld)
			RAW_ANCHOR_MAP_CODEC.optionalFieldOf("anchors", Map.of()).forGetter(s -> Map.of()),
			RESOURCE_MAP_CODEC.optionalFieldOf("resources", Map.of()).forGetter(s -> Map.of())
	).apply(instance, SpatialSnapshot::decode));

	private static final Codec<MilestoneRecord> MILESTONE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("key").forGetter(MilestoneRecord::key),
			Codec.STRING.optionalFieldOf("detail", "").forGetter(MilestoneRecord::detail),
			Codec.LONG.optionalFieldOf("time", 0L).forGetter(MilestoneRecord::gameTime)
	).apply(instance, MilestoneRecord::new));

	private static final Codec<LongTermStats> LONG_TERM_STATS_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.optionalFieldOf("days", 0).forGetter(LongTermStats::daysTogether),
			Codec.INT.optionalFieldOf("kills", 0).forGetter(LongTermStats::mobsKilledTogether),
			Codec.INT.optionalFieldOf("rescues", 0).forGetter(LongTermStats::timesRescuedOwner),
			Codec.INT.optionalFieldOf("mined", 0).forGetter(LongTermStats::blocksMinedTogether),
			Codec.INT.optionalFieldOf("tasks", 0).forGetter(LongTermStats::tasksCompleted),
			Codec.INT.optionalFieldOf("explores", 0).forGetter(LongTermStats::explorationsCompleted)
	).apply(instance, LongTermStats::new));

	public static final Codec<LongTermMemory.Snapshot> LONG_TERM_MEMORY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			MILESTONE_CODEC.listOf().optionalFieldOf("milestones", List.of()).forGetter(LongTermMemory.Snapshot::milestones),
			LONG_TERM_STATS_CODEC.optionalFieldOf("stats", LongTermStats.EMPTY).forGetter(LongTermMemory.Snapshot::stats),
			Codec.LONG.optionalFieldOf("last_day", -1L).forGetter(LongTermMemory.Snapshot::lastObservedDayIndex),
			Codec.STRING.optionalFieldOf("fav_food", "").forGetter(LongTermMemory.Snapshot::favoredFoodId),
			UUIDUtil.STRING_CODEC.listOf().optionalFieldOf("owner_pets", List.of()).forGetter(LongTermMemory.Snapshot::ownerPets)
	).apply(instance, LongTermMemory.Snapshot::new));

	public static final Codec<Map<String, String>> MODULE_DATA_CODEC =
			Codec.unboundedMap(Codec.STRING, Codec.STRING);

	private BrainMemoryCodecs() {
	}

	private static List<String> encodeCategories(ChestRecord record) {
		if (record.categories().isEmpty()) {
			return List.of();
		}
		List<String> out = new ArrayList<>(record.categories().size());
		for (ChestCategory c : record.categories()) {
			out.add(c.name().toLowerCase(Locale.ROOT));
		}
		return out;
	}

	private static ChestRecord decodeChestRecord(BlockPos3i pos, List<String> rawCats, long inspected) {
		EnumSet<ChestCategory> cats = EnumSet.noneOf(ChestCategory.class);
		if (rawCats != null) {
			for (String raw : rawCats) {
				if (raw == null) {
					continue;
				}
				try {
					cats.add(ChestCategory.valueOf(raw.toUpperCase(Locale.ROOT)));
				} catch (IllegalArgumentException ignored) {
				}
			}
		}
		return new ChestRecord(pos, cats, inspected);
	}

	public record DimensionSnapshot(
			Map<PointOfInterest.Kind, BlockPos3i> anchors,
			Map<String, List<BlockPos3i>> resources,
			List<ChestRecord> chests,
			List<DangerZone> dangerZones) {

		public static final DimensionSnapshot EMPTY = new DimensionSnapshot(Map.of(), Map.of(), List.of(), List.of());

		Map<String, BlockPos3i> encodeAnchors() {
			if (anchors == null || anchors.isEmpty()) {
				return Map.of();
			}
			Map<String, BlockPos3i> encoded = new HashMap<>(anchors.size());
			for (var entry : anchors.entrySet()) {
				encoded.put(entry.getKey().name().toLowerCase(Locale.ROOT), entry.getValue());
			}
			return encoded;
		}

		static DimensionSnapshot decode(
				Map<String, BlockPos3i> rawAnchors,
				Map<String, List<BlockPos3i>> rawResources,
				List<ChestRecord> chests,
				List<DangerZone> dangers) {
			EnumMap<PointOfInterest.Kind, BlockPos3i> decodedAnchors = new EnumMap<>(PointOfInterest.Kind.class);
			if (rawAnchors != null) {
				for (var entry : rawAnchors.entrySet()) {
					if (entry.getKey() == null || entry.getValue() == null) {
						continue;
					}
					try {
						decodedAnchors.put(
								PointOfInterest.Kind.valueOf(entry.getKey().toUpperCase(Locale.ROOT)),
								entry.getValue());
					} catch (IllegalArgumentException ignored) {
					}
				}
			}
			return new DimensionSnapshot(
					decodedAnchors.isEmpty() ? Map.of() : Map.copyOf(decodedAnchors),
					rawResources == null || rawResources.isEmpty() ? Map.of() : Map.copyOf(rawResources),
					chests == null || chests.isEmpty() ? List.of() : List.copyOf(chests),
					dangers == null || dangers.isEmpty() ? List.of() : List.copyOf(dangers));
		}

		SpatialMemory.DimensionData toData() {
			return new SpatialMemory.DimensionData(anchors, resources, chests, dangerZones);
		}
	}

	public record SpatialSnapshot(Map<String, DimensionSnapshot> dimensions) {
		public static final SpatialSnapshot EMPTY = new SpatialSnapshot(Map.of());

		public static SpatialSnapshot from(SpatialMemory memory) {
			if (memory == null) {
				return EMPTY;
			}
			Map<String, SpatialMemory.DimensionData> all = memory.snapshotAllDimensions();
			if (all.isEmpty()) {
				return EMPTY;
			}
			Map<String, DimensionSnapshot> mapped = new HashMap<>(all.size());
			for (var entry : all.entrySet()) {
				SpatialMemory.DimensionData d = entry.getValue();
				mapped.put(entry.getKey(), new DimensionSnapshot(
						d.anchors(), d.resourceSpots(), d.chests(), d.dangerZones()));
			}
			return new SpatialSnapshot(Map.copyOf(mapped));
		}

		public void applyTo(SpatialMemory memory) {
			if (memory == null) {
				return;
			}
			if (dimensions == null || dimensions.isEmpty()) {
				memory.clear();
				return;
			}
			Map<String, SpatialMemory.DimensionData> dataMap = new HashMap<>(dimensions.size());
			for (var entry : dimensions.entrySet()) {
				dataMap.put(entry.getKey(), entry.getValue().toData());
			}
			memory.loadAllDimensions(dataMap);
		}

		static SpatialSnapshot decode(
				Map<String, DimensionSnapshot> dims,
				Map<String, BlockPos3i> legacyAnchors,
				Map<String, List<BlockPos3i>> legacyResources) {
			if (dims != null && !dims.isEmpty()) {
				return new SpatialSnapshot(Map.copyOf(dims));
			}
			if ((legacyAnchors != null && !legacyAnchors.isEmpty())
					|| (legacyResources != null && !legacyResources.isEmpty())) {
				DimensionSnapshot migrated = DimensionSnapshot.decode(legacyAnchors, legacyResources, List.of(), List.of());
				return new SpatialSnapshot(Map.of(SpatialMemoryView.DEFAULT_DIMENSION, migrated));
			}
			return EMPTY;
		}
	}
}
