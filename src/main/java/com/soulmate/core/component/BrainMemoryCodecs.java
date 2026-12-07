package com.soulmate.core.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.ai.mind.SpatialMemory;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.PointOfInterest;
import net.minecraft.core.BlockPos;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mojang DFU codecs for persisting Brain v2 cognitive state ({@link PersonalityProfile} and {@link SpatialMemory})
 * inside entity NBT and {@link com.soulmate.core.state.CompanionRecord} without polluting {@code com.soulmate.api}.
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

	public static final Codec<SpatialSnapshot> SPATIAL_SNAPSHOT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
			RAW_ANCHOR_MAP_CODEC.optionalFieldOf("anchors", Map.of()).forGetter(SpatialSnapshot::encodeAnchors),
			RESOURCE_MAP_CODEC.optionalFieldOf("resources", Map.of()).forGetter(SpatialSnapshot::resources)
	).apply(instance, SpatialSnapshot::decode));

	private BrainMemoryCodecs() {
	}

	public record SpatialSnapshot(
			Map<PointOfInterest.Kind, BlockPos3i> anchors,
			Map<String, List<BlockPos3i>> resources) {

		public static final SpatialSnapshot EMPTY = new SpatialSnapshot(Map.of(), Map.of());

		public static SpatialSnapshot from(SpatialMemory memory) {
			if (memory == null) {
				return EMPTY;
			}
			return new SpatialSnapshot(memory.snapshotAnchors(), memory.snapshotResourceSpots());
		}

		public void applyTo(SpatialMemory memory) {
			if (memory == null) {
				return;
			}
			memory.loadAnchors(anchors);
			memory.loadResourceSpots(resources);
		}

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

		static SpatialSnapshot decode(Map<String, BlockPos3i> rawAnchors, Map<String, List<BlockPos3i>> rawResources) {
			EnumMap<PointOfInterest.Kind, BlockPos3i> decodedAnchors = new EnumMap<>(PointOfInterest.Kind.class);
			if (rawAnchors != null) {
				for (var entry : rawAnchors.entrySet()) {
					if (entry.getKey() == null || entry.getValue() == null) {
						continue;
					}
					try {
						PointOfInterest.Kind kind = PointOfInterest.Kind.valueOf(entry.getKey().toUpperCase(Locale.ROOT));
						decodedAnchors.put(kind, entry.getValue());
					} catch (IllegalArgumentException ignored) {
						// Forward-compatible: ignore unknown future POI kinds
					}
				}
			}
			return new SpatialSnapshot(
					decodedAnchors.isEmpty() ? Map.of() : Map.copyOf(decodedAnchors),
					rawResources == null || rawResources.isEmpty() ? Map.of() : Map.copyOf(rawResources));
		}
	}
}
