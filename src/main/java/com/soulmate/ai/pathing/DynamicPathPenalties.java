package com.soulmate.ai.pathing;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;

import java.util.List;

/**
 * Pure-Java temporary failure heatmap and dynamic threat cost field for 3D A*.
 * Records cells where physical execution stalled (e.g. modded blocks, berry corners, tight ledges)
 * so subsequent replans automatically route around them, and overlays dynamic danger zones (swelling creepers).
 */
public final class DynamicPathPenalties {
	private static final double MAX_CELL_PENALTY = 80.0;
	private static final int MAX_ENTRIES = 128;

	private final Long2DoubleOpenHashMap cellPenalties = new Long2DoubleOpenHashMap(32);
	private final Long2LongOpenHashMap cellExpiry = new Long2LongOpenHashMap(32);

	public DynamicPathPenalties() {
		this.cellPenalties.defaultReturnValue(0.0);
		this.cellExpiry.defaultReturnValue(Long.MIN_VALUE);
	}

	public void recordFailure(int x, int y, int z, double penalty, long durationTicks, long gameTime) {
		if (penalty <= 0.0 || durationTicks <= 0L) {
			return;
		}
		if (cellPenalties.size() >= MAX_ENTRIES) {
			pruneExpired(gameTime);
			if (cellPenalties.size() >= MAX_ENTRIES) {
				cellPenalties.clear();
				cellExpiry.clear();
			}
		}
		long key = AStarPathfinder.packPos(x, y, z);
		long exp = cellExpiry.get(key);
		double existing = (exp != Long.MIN_VALUE && gameTime < exp) ? cellPenalties.get(key) : 0.0;
		cellPenalties.put(key, Math.min(MAX_CELL_PENALTY, existing + penalty));
		cellExpiry.put(key, gameTime + durationTicks);
	}

	public double penaltyAt(int x, int y, int z, long gameTime) {
		if (cellPenalties.isEmpty()) {
			return 0.0;
		}
		long key = AStarPathfinder.packPos(x, y, z);
		long exp = cellExpiry.get(key);
		if (exp == Long.MIN_VALUE) {
			return 0.0;
		}
		if (gameTime >= exp) {
			cellPenalties.remove(key);
			cellExpiry.remove(key);
			return 0.0;
		}
		return cellPenalties.get(key);
	}

	public void pruneExpired(long gameTime) {
		if (cellExpiry.isEmpty()) {
			return;
		}
		var it = cellExpiry.long2LongEntrySet().fastIterator();
		while (it.hasNext()) {
			var entry = it.next();
			if (gameTime >= entry.getLongValue()) {
				cellPenalties.remove(entry.getLongKey());
				it.remove();
			}
		}
	}

	public int size() {
		return cellPenalties.size();
	}

	public void clear() {
		cellPenalties.clear();
		cellExpiry.clear();
	}

	/**
	 * Spherical dynamic threat cost zone (e.g. swelling creeper or active hostile mob).
	 */
	public record ThreatZone(double x, double y, double z, double radius, double peakPenalty) {
		public double penaltyAt(int bx, int by, int bz) {
			double dx = (bx + 0.5) - x;
			double dy = (by + 0.5) - y;
			double dz = (bz + 0.5) - z;
			double distSq = dx * dx + dy * dy + dz * dz;
			double rSq = radius * radius;
			if (distSq >= rSq || radius <= 0.0) {
				return 0.0;
			}
			double factor = 1.0 - (Math.sqrt(distSq) / radius);
			return peakPenalty * factor;
		}
	}

	public static double sumThreatPenalties(List<ThreatZone> zones, int bx, int by, int bz) {
		if (zones == null || zones.isEmpty()) {
			return 0.0;
		}
		double sum = 0.0;
		for (int i = 0; i < zones.size(); i++) {
			sum += zones.get(i).penaltyAt(bx, by, bz);
		}
		return sum;
	}
}
