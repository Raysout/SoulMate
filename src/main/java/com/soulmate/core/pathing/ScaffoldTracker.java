package com.soulmate.core.pathing;

import net.minecraft.core.BlockPos;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lightweight bounded memory of temporary scaffold blocks placed by the companion ({@code PILLAR_UP} / {@code PLACE_BRIDGE}).
 * Enables {@link MinecraftTerrainView} to discount dismantling own scaffolds so the companion cleans up its pillars
 * on descent and reclaims its building blocks.
 */
public final class ScaffoldTracker {
	private static final int MAX_ENTRIES = 24;
	private static final long ENTRY_TTL_TICKS = 2400L;

	private final LinkedHashMap<Long, Long> placedAtByPos = new LinkedHashMap<>(MAX_ENTRIES + 4, 0.75f, false);

	public void recordPlaced(BlockPos pos, long gameTime) {
		if (pos == null) {
			return;
		}
		pruneExpired(gameTime);
		long key = pos.asLong();
		placedAtByPos.remove(key);
		placedAtByPos.put(key, gameTime);
		while (placedAtByPos.size() > MAX_ENTRIES) {
			Iterator<Long> it = placedAtByPos.keySet().iterator();
			if (it.hasNext()) {
				it.next();
				it.remove();
			} else {
				break;
			}
		}
	}

	public void remove(BlockPos pos) {
		if (pos != null) {
			placedAtByPos.remove(pos.asLong());
		}
	}

	public boolean contains(int x, int y, int z, long gameTime) {
		Long placedAt = placedAtByPos.get(BlockPos.asLong(x, y, z));
		if (placedAt == null) {
			return false;
		}
		if (gameTime - placedAt > ENTRY_TTL_TICKS) {
			placedAtByPos.remove(BlockPos.asLong(x, y, z));
			return false;
		}
		return true;
	}

	public boolean isStandingOnOwnScaffold(BlockPos feetPos, long gameTime) {
		if (feetPos == null) {
			return false;
		}
		return contains(feetPos.getX(), feetPos.getY() - 1, feetPos.getZ(), gameTime);
	}

	public void pruneExpired(long gameTime) {
		if (placedAtByPos.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<Long, Long>> it = placedAtByPos.entrySet().iterator();
		while (it.hasNext()) {
			if (gameTime - it.next().getValue() > ENTRY_TTL_TICKS) {
				it.remove();
			}
		}
	}

	public int size() {
		return placedAtByPos.size();
	}

	public void clear() {
		placedAtByPos.clear();
	}
}
