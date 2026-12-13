package com.soulmate.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.soulmate.SoulMateMod;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Server/common configuration persisted at {@code config/soulmate.json}.
 * Safe to query from both dedicated/integrated servers and pure JUnit tests (falls back to {@link #DEFAULTS}).
 */
public record SoulMateConfig(
		int astarMaxNodes,
		long astarTimeBudgetNanos,
		long globalAstarTimeBudgetNanos,
		double teleportFallbackDistance,
		boolean hungerEnabled,
		boolean autoArmorEnabled,
		boolean allowTerrainModification,
		boolean respectMobGriefing,
		boolean allowAutoContainerAccess,
		boolean allowUnrememberedChestBorrowing,
		boolean autoSpawnOnJoin,
		boolean ownerFriendlyFire,
		int shelterScanCacheTicks,
		int poiScanCacheTicks,
		int passivePickupIntervalTicks,
		int exploreSearchRadius,
		int maxExploreSeconds) {

	private static final int DEFAULT_ASTAR_MAX_NODES = 900;
	private static final long DEFAULT_ASTAR_TIME_BUDGET_NANOS = 1_200_000L;
	private static final long DEFAULT_GLOBAL_ASTAR_TIME_BUDGET_NANOS = 2_500_000L;
	private static final double DEFAULT_TELEPORT_FALLBACK_DISTANCE = 28.0;
	private static final int DEFAULT_SHELTER_SCAN_CACHE_TICKS = 50;
	private static final int DEFAULT_POI_SCAN_CACHE_TICKS = 40;
	private static final int DEFAULT_PASSIVE_PICKUP_INTERVAL_TICKS = 4;
	private static final int DEFAULT_EXPLORE_SEARCH_RADIUS = 72;
	private static final int DEFAULT_MAX_EXPLORE_SECONDS = 75;

	public static final SoulMateConfig DEFAULTS = new SoulMateConfig(
			DEFAULT_ASTAR_MAX_NODES,
			DEFAULT_ASTAR_TIME_BUDGET_NANOS,
			DEFAULT_GLOBAL_ASTAR_TIME_BUDGET_NANOS,
			DEFAULT_TELEPORT_FALLBACK_DISTANCE,
			true,
			true,
			false,
			true,
			true,
			false,
			true,
			false,
			DEFAULT_SHELTER_SCAN_CACHE_TICKS,
			DEFAULT_POI_SCAN_CACHE_TICKS,
			DEFAULT_PASSIVE_PICKUP_INTERVAL_TICKS,
			DEFAULT_EXPLORE_SEARCH_RADIUS,
			DEFAULT_MAX_EXPLORE_SECONDS);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static volatile SoulMateConfig current = DEFAULTS;

	public SoulMateConfig {
		astarMaxNodes = clampInt(astarMaxNodes, 150, 4000, DEFAULT_ASTAR_MAX_NODES);
		astarTimeBudgetNanos = clampLong(astarTimeBudgetNanos, 200_000L, 5_000_000L, DEFAULT_ASTAR_TIME_BUDGET_NANOS);
		globalAstarTimeBudgetNanos = clampLong(globalAstarTimeBudgetNanos, 500_000L, 15_000_000L, DEFAULT_GLOBAL_ASTAR_TIME_BUDGET_NANOS);
		teleportFallbackDistance = clampDouble(teleportFallbackDistance, 12.0, 96.0, DEFAULT_TELEPORT_FALLBACK_DISTANCE);
		shelterScanCacheTicks = clampInt(shelterScanCacheTicks, 10, 200, DEFAULT_SHELTER_SCAN_CACHE_TICKS);
		poiScanCacheTicks = clampInt(poiScanCacheTicks, 10, 200, DEFAULT_POI_SCAN_CACHE_TICKS);
		passivePickupIntervalTicks = clampInt(passivePickupIntervalTicks, 2, 20, DEFAULT_PASSIVE_PICKUP_INTERVAL_TICKS);
		exploreSearchRadius = exploreSearchRadius <= 0 ? 0 : Math.min(100, Math.max(24, exploreSearchRadius));
		maxExploreSeconds = clampInt(maxExploreSeconds, 15, 180, DEFAULT_MAX_EXPLORE_SECONDS);
	}

	public SoulMateConfig withExploreSearchRadius(int radius) {
		return new SoulMateConfig(
				astarMaxNodes, astarTimeBudgetNanos, globalAstarTimeBudgetNanos, teleportFallbackDistance,
				hungerEnabled, autoArmorEnabled, allowTerrainModification,
				respectMobGriefing, allowAutoContainerAccess, allowUnrememberedChestBorrowing, autoSpawnOnJoin, ownerFriendlyFire,
				shelterScanCacheTicks, poiScanCacheTicks, passivePickupIntervalTicks,
				radius, maxExploreSeconds);
	}

	public SoulMateConfig withAllowTerrainModification(boolean allow) {
		return new SoulMateConfig(
				astarMaxNodes, astarTimeBudgetNanos, globalAstarTimeBudgetNanos, teleportFallbackDistance,
				hungerEnabled, autoArmorEnabled, allow,
				respectMobGriefing, allowAutoContainerAccess, allowUnrememberedChestBorrowing, autoSpawnOnJoin, ownerFriendlyFire,
				shelterScanCacheTicks, poiScanCacheTicks, passivePickupIntervalTicks,
				exploreSearchRadius, maxExploreSeconds);
	}

	public static SoulMateConfig current() {
		return current;
	}

	public static void setForTesting(SoulMateConfig config) {
		current = config != null ? config : DEFAULTS;
	}

	public static SoulMateConfig loadOrCreate(Path filePath) {
		if (filePath == null) {
			current = DEFAULTS;
			return current;
		}
		if (Files.isRegularFile(filePath)) {
			try (Reader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8)) {
				RawConfig raw = GSON.fromJson(reader, RawConfig.class);
				if (raw != null) {
					SoulMateConfig loaded = raw.toValidated();
					current = loaded;
					// Rewrite normalized file so newly added fields appear automatically
					saveQuietly(filePath, loaded);
					return loaded;
				}
			} catch (Exception e) {
				SoulMateMod.LOGGER.warn("Failed to read SoulMate config at {}, using defaults: {}", filePath, e.getMessage());
			}
		}
		current = DEFAULTS;
		saveQuietly(filePath, DEFAULTS);
		return current;
	}

	private static void saveQuietly(Path filePath, SoulMateConfig config) {
		try {
			Path parent = filePath.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			try (Writer writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
				GSON.toJson(RawConfig.from(config), writer);
			}
		} catch (IOException e) {
			SoulMateMod.LOGGER.warn("Failed to write SoulMate config at {}: {}", filePath, e.getMessage());
		}
	}

	private static int clampInt(int value, int min, int max, int fallback) {
		if (value <= 0) {
			return fallback;
		}
		return Math.max(min, Math.min(max, value));
	}

	private static long clampLong(long value, long min, long max, long fallback) {
		if (value <= 0L) {
			return fallback;
		}
		return Math.max(min, Math.min(max, value));
	}

	private static double clampDouble(double value, double min, double max, double fallback) {
		if (!Double.isFinite(value) || value <= 0.0) {
			return fallback;
		}
		return Math.max(min, Math.min(max, value));
	}

	private static final class RawConfig {
		Integer astarMaxNodes;
		Long astarTimeBudgetNanos;
		Long globalAstarTimeBudgetNanos;
		Double teleportFallbackDistance;
		Boolean hungerEnabled;
		Boolean autoArmorEnabled;
		Boolean allowTerrainModification;
		Boolean respectMobGriefing;
		Boolean allowAutoContainerAccess;
		Boolean allowUnrememberedChestBorrowing;
		Boolean autoSpawnOnJoin;
		Boolean ownerFriendlyFire;
		Integer shelterScanCacheTicks;
		Integer poiScanCacheTicks;
		Integer passivePickupIntervalTicks;
		Integer exploreSearchRadius;
		Integer maxExploreSeconds;

		static RawConfig from(SoulMateConfig cfg) {
			RawConfig raw = new RawConfig();
			raw.astarMaxNodes = cfg.astarMaxNodes;
			raw.astarTimeBudgetNanos = cfg.astarTimeBudgetNanos;
			raw.globalAstarTimeBudgetNanos = cfg.globalAstarTimeBudgetNanos;
			raw.teleportFallbackDistance = cfg.teleportFallbackDistance;
			raw.hungerEnabled = cfg.hungerEnabled;
			raw.autoArmorEnabled = cfg.autoArmorEnabled;
			raw.allowTerrainModification = cfg.allowTerrainModification;
			raw.respectMobGriefing = cfg.respectMobGriefing;
			raw.allowAutoContainerAccess = cfg.allowAutoContainerAccess;
			raw.allowUnrememberedChestBorrowing = cfg.allowUnrememberedChestBorrowing;
			raw.autoSpawnOnJoin = cfg.autoSpawnOnJoin;
			raw.ownerFriendlyFire = cfg.ownerFriendlyFire;
			raw.shelterScanCacheTicks = cfg.shelterScanCacheTicks;
			raw.poiScanCacheTicks = cfg.poiScanCacheTicks;
			raw.passivePickupIntervalTicks = cfg.passivePickupIntervalTicks;
			raw.exploreSearchRadius = cfg.exploreSearchRadius;
			raw.maxExploreSeconds = cfg.maxExploreSeconds;
			return raw;
		}

		SoulMateConfig toValidated() {
			return new SoulMateConfig(
					astarMaxNodes != null ? astarMaxNodes : DEFAULTS.astarMaxNodes,
					astarTimeBudgetNanos != null ? astarTimeBudgetNanos : DEFAULTS.astarTimeBudgetNanos,
					globalAstarTimeBudgetNanos != null ? globalAstarTimeBudgetNanos : DEFAULTS.globalAstarTimeBudgetNanos,
					teleportFallbackDistance != null ? teleportFallbackDistance : DEFAULTS.teleportFallbackDistance,
					hungerEnabled != null ? hungerEnabled : DEFAULTS.hungerEnabled,
					autoArmorEnabled != null ? autoArmorEnabled : DEFAULTS.autoArmorEnabled,
					allowTerrainModification != null ? allowTerrainModification : DEFAULTS.allowTerrainModification,
					respectMobGriefing != null ? respectMobGriefing : DEFAULTS.respectMobGriefing,
					allowAutoContainerAccess != null ? allowAutoContainerAccess : DEFAULTS.allowAutoContainerAccess,
					allowUnrememberedChestBorrowing != null ? allowUnrememberedChestBorrowing : DEFAULTS.allowUnrememberedChestBorrowing,
					autoSpawnOnJoin != null ? autoSpawnOnJoin : DEFAULTS.autoSpawnOnJoin,
					ownerFriendlyFire != null ? ownerFriendlyFire : DEFAULTS.ownerFriendlyFire,
					shelterScanCacheTicks != null ? shelterScanCacheTicks : DEFAULTS.shelterScanCacheTicks,
					poiScanCacheTicks != null ? poiScanCacheTicks : DEFAULTS.poiScanCacheTicks,
					passivePickupIntervalTicks != null ? passivePickupIntervalTicks : DEFAULTS.passivePickupIntervalTicks,
					exploreSearchRadius != null ? exploreSearchRadius : DEFAULTS.exploreSearchRadius,
					maxExploreSeconds != null ? maxExploreSeconds : DEFAULTS.maxExploreSeconds);
		}
	}
}
