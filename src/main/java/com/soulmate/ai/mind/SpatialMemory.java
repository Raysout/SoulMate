package com.soulmate.ai.mind;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.SpatialMemoryView;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure-Java spatial memory of the owner's base/home anchors (bed, workstation, chest, campfire).
 * Prioritizes {@code BED -> WORKSTATION -> CHEST -> CAMPFIRE} when resolving the primary home anchor.
 */
public final class SpatialMemory implements SpatialMemoryView {
	private static final PointOfInterest.Kind[] HOME_PRIORITY = {
			PointOfInterest.Kind.BED,
			PointOfInterest.Kind.WORKSTATION,
			PointOfInterest.Kind.CHEST,
			PointOfInterest.Kind.CAMPFIRE
	};

	private final EnumMap<PointOfInterest.Kind, BlockPos3i> anchors = new EnumMap<>(PointOfInterest.Kind.class);

	@Override
	public void rememberAnchor(PointOfInterest.Kind kind, BlockPos3i pos, long gameTime) {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(pos, "pos");
		if (kind == PointOfInterest.Kind.FLOWER || kind == PointOfInterest.Kind.SHELTER) {
			return;
		}
		anchors.put(kind, pos);
	}

	@Override
	public Optional<BlockPos3i> homeAnchor() {
		for (PointOfInterest.Kind kind : HOME_PRIORITY) {
			BlockPos3i pos = anchors.get(kind);
			if (pos != null) {
				return Optional.of(pos);
			}
		}
		return Optional.empty();
	}

	@Override
	public Optional<BlockPos3i> anchorOf(PointOfInterest.Kind kind) {
		return Optional.ofNullable(anchors.get(kind));
	}

	@Override
	public Map<PointOfInterest.Kind, BlockPos3i> snapshotAnchors() {
		return Collections.unmodifiableMap(new EnumMap<>(anchors));
	}

	public void loadAnchors(Map<PointOfInterest.Kind, BlockPos3i> saved) {
		anchors.clear();
		if (saved != null) {
			anchors.putAll(saved);
		}
	}

	public void clear() {
		anchors.clear();
	}
}
