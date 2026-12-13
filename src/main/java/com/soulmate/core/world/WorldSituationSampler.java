package com.soulmate.core.world;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Optional;

/**
 * Lightweight, allocation-conscious world sampler building an immutable {@link WorldSituation}
 * for {@code SituationSensor}. Keeps combat threat checks strictly scoped around the owner
 * and discovers nearby points of interest and rain shelters cleanly.
 */
public final class WorldSituationSampler {
	public static final double OWNER_PROTECT_RADIUS = 8.0;
	private static final double OWNER_PROTECT_RADIUS_SQ = OWNER_PROTECT_RADIUS * OWNER_PROTECT_RADIUS;
	private static final double MOVING_SPEED_SQ = 0.0025;
	private static final int POI_SCAN_RADIUS = 6;
	private static final int SHELTER_SCAN_RADIUS = 8;
	private static final int CACHE_MOVE_INVALIDATE_SQ = 16;

	/**
	 * Per-companion TTL cache preventing redundant shelter/POI full-volume scans at 2 Hz.
	 */
	public static final class SamplerCache {
		private long lastShelterTick = Long.MIN_VALUE;
		private BlockPos lastShelterOrigin = BlockPos.ZERO;
		private Optional<BlockPos3i> cachedShelter = Optional.empty();

		private long lastPoiTick = Long.MIN_VALUE;
		private BlockPos lastPoiOrigin = BlockPos.ZERO;
		private Optional<PointOfInterest> cachedPoi = Optional.empty();

		public void clear() {
			lastShelterTick = Long.MIN_VALUE;
			lastPoiTick = Long.MIN_VALUE;
			cachedShelter = Optional.empty();
			cachedPoi = Optional.empty();
		}
	}

	private WorldSituationSampler() {
	}

	public static WorldSituation sample(CompanionEntity companion, ServerLevel level, ServerPlayer owner) {
		long now = level.getGameTime();
		BlockPos pos = companion.blockPosition();
		// Global rain status (independent of roof overhead, which is tracked separately in underRoof)
		boolean raining = level.isRaining();
		boolean nightTime = level.isDarkOutside();
		int blockLight = level.getMaxLocalRawBrightness(pos);
		boolean underRoof = isUnderPhysicalRoof(level, pos.getX(), pos.getY(), pos.getZ());

		if (owner == null || owner.level() != level || !owner.isAlive()) {
			return new WorldSituation(
					false,
					Double.MAX_VALUE,
					1.0f,
					false,
					false,
					OwnerActivity.UNKNOWN,
					raining,
					nightTime,
					blockLight,
					underRoof,
					false,
					Double.MAX_VALUE,
					Optional.empty(),
					Optional.empty(),
					now);
		}

		double ownerDistSq = companion.distanceToSqr(owner);
		float maxHp = Math.max(1.0f, owner.getMaxHealth());
		float healthRatio = Math.max(0.0f, Math.min(1.0f, owner.getHealth() / maxHp));
		boolean ownerHungry = !owner.isCreative() && !owner.isSpectator() && owner.getFoodData().getFoodLevel() <= 10;
		boolean ownerCrouchGreeting = companion.brain().bodyLanguage().hasPendingOwnerCrouchGreeting(now);
		OwnerActivity activity = classifyOwnerActivity(owner, healthRatio);

		double nearestThreatDistSq = findThreatNearOwnerDistSq(companion, level, owner);
		boolean hostileNearOwner = nearestThreatDistSq <= OWNER_PROTECT_RADIUS_SQ;

		SamplerCache cache = companion.brain().samplerCache();
		SoulMateConfig cfg = SoulMateConfig.current();
		Optional<BlockPos3i> nearbyShelter = (raining && !underRoof)
				? resolveCachedShelter(level, pos, owner.blockPosition(), now, cfg.shelterScanCacheTicks(), cache)
				: Optional.empty();
		Optional<PointOfInterest> nearbyPoi = (!hostileNearOwner && ownerDistSq <= 100.0)
				? resolveCachedPoi(companion, level, pos, now, cfg.poiScanCacheTicks(), cache)
				: Optional.empty();

		return new WorldSituation(
				true,
				ownerDistSq,
				healthRatio,
				ownerHungry,
				ownerCrouchGreeting,
				activity,
				raining,
				nightTime,
				blockLight,
				underRoof,
				hostileNearOwner,
				nearestThreatDistSq,
				nearbyPoi,
				nearbyShelter,
				now);
	}

	private static OwnerActivity classifyOwnerActivity(ServerPlayer owner, float healthRatio) {
		if (owner.isSleeping()) {
			return OwnerActivity.SLEEPING;
		}
		if (healthRatio <= 0.5f) {
			return OwnerActivity.LOW_HEALTH;
		}
		if (owner.isShiftKeyDown() || owner.isCrouching()) {
			return OwnerActivity.CROUCHING;
		}
		if (owner.isInWater()) {
			return OwnerActivity.IN_WATER;
		}
		if (owner.getDeltaMovement().horizontalDistanceSqr() > MOVING_SPEED_SQ) {
			return OwnerActivity.MOVING;
		}
		return OwnerActivity.IDLE;
	}

	private static double findThreatNearOwnerDistSq(CompanionEntity companion, ServerLevel level, ServerPlayer owner) {
		double bestDistSq = Double.MAX_VALUE;

		// 1. Check direct recent attacker of the owner if still close enough to defend without suicidal chases
		LivingEntity attacker = owner.getLastHurtByMob();
		if (attacker != null && attacker.isAlive() && attacker.level() == level && attacker instanceof Enemy) {
			double dSq = attacker.distanceToSqr(owner);
			if (dSq <= OWNER_PROTECT_RADIUS_SQ * 1.5) {
				bestDistSq = Math.min(bestDistSq, dSq);
			}
		}

		// 2. Check hostile mobs within the strict defensive radius around the owner
		AABB box = owner.getBoundingBox().inflate(OWNER_PROTECT_RADIUS);
		List<Monster> monsters = level.getEntitiesOfClass(
				Monster.class,
				box,
				mob -> mob.isAlive() && !mob.isRemoved() && shouldDefendAgainst(companion, owner, mob));
		for (int i = 0; i < monsters.size(); i++) {
			Monster mob = monsters.get(i);
			double dSq = mob.distanceToSqr(owner);
			if (dSq < bestDistSq) {
				bestDistSq = dSq;
			}
		}
		return bestDistSq;
	}

	/**
	 * Do not proactively run out to provoke passive Creepers standing > 4 blocks away (especially when owner is
	 * in Creative or the Creeper isn't targeting anyone), preventing unnecessary explosions near the player.
	 */
	public static boolean shouldDefendAgainst(CompanionEntity companion, ServerPlayer owner, Mob mob) {
		if (mob == null || !mob.isAlive() || mob.hasCustomName()) {
			return false;
		}
		boolean activelyTargetingAlly = mob.getTarget() == owner
				|| mob.getTarget() == companion
				|| owner.getLastHurtByMob() == mob
				|| companion.getLastHurtByMob() == mob;
		if (mob instanceof Creeper creeper) {
			boolean activelyThreatening = activelyTargetingAlly
					|| creeper.isIgnited()
					|| creeper.getSwellDir() > 0;
			if (!activelyThreatening && (owner.isCreative() || owner.isSpectator() || creeper.distanceToSqr(owner) > 16.0)) {
				return false;
			}
			return true;
		}
		// Never provoke neutral mobs (Endermen, Zombified Piglins, Piglins, daytime Spiders) unless already aggroed
		if (mob instanceof NeutralMob || mob instanceof AbstractPiglin || mob instanceof Spider) {
			return activelyTargetingAlly;
		}
		return true;
	}

	private static Optional<BlockPos3i> resolveCachedShelter(
			ServerLevel level, BlockPos origin, BlockPos ownerPos, long now, int ttlTicks, SamplerCache cache) {
		boolean fresh = cache.lastShelterTick != Long.MIN_VALUE
				&& (now - cache.lastShelterTick) < ttlTicks
				&& origin.distSqr(cache.lastShelterOrigin) <= CACHE_MOVE_INVALIDATE_SQ;
		if (fresh) {
			// Verify cached shelter is still near owner and under roof
			if (cache.cachedShelter.isPresent()) {
				BlockPos3i s = cache.cachedShelter.get();
				int odx = s.x() - ownerPos.getX();
				int odz = s.z() - ownerPos.getZ();
				if (odx * odx + odz * odz <= 100 && isUnderPhysicalRoof(level, s.x(), s.y(), s.z())) {
					return cache.cachedShelter;
				}
			} else {
				return Optional.empty();
			}
		}
		Optional<BlockPos3i> found = findNearbyShelter(level, origin, ownerPos);
		cache.lastShelterTick = now;
		cache.lastShelterOrigin = origin.immutable();
		cache.cachedShelter = found;
		return found;
	}

	private static Optional<PointOfInterest> resolveCachedPoi(
			CompanionEntity companion, ServerLevel level, BlockPos origin, long now, int ttlTicks, SamplerCache cache) {
		boolean fresh = cache.lastPoiTick != Long.MIN_VALUE
				&& (now - cache.lastPoiTick) < ttlTicks
				&& origin.distSqr(cache.lastPoiOrigin) <= CACHE_MOVE_INVALIDATE_SQ;
		if (fresh) {
			return cache.cachedPoi;
		}
		Optional<PointOfInterest> found = findNearbyPoi(companion, level, origin);
		cache.lastPoiTick = now;
		cache.lastPoiOrigin = origin.immutable();
		cache.cachedPoi = found;
		return found;
	}

	private static Optional<BlockPos3i> findNearbyShelter(ServerLevel level, BlockPos origin, BlockPos ownerPos) {
		BlockPos.MutableBlockPos feet = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos head = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos floor = new BlockPos.MutableBlockPos();
		BlockPos3i best = null;
		int bestDistSq = Integer.MAX_VALUE;
		int lastChunkX = Integer.MIN_VALUE;
		int lastChunkZ = Integer.MIN_VALUE;
		LevelChunk chunk = null;

		for (int dx = -SHELTER_SCAN_RADIUS; dx <= SHELTER_SCAN_RADIUS; dx++) {
			int x = origin.getX() + dx;
			int ownerDx = x - ownerPos.getX();
			if (ownerDx * ownerDx > 100) {
				continue;
			}
			for (int dz = -SHELTER_SCAN_RADIUS; dz <= SHELTER_SCAN_RADIUS; dz++) {
				int z = origin.getZ() + dz;
				int ownerDz = z - ownerPos.getZ();
				if (ownerDx * ownerDx + ownerDz * ownerDz > 100) {
					continue;
				}
				int cx = x >> 4;
				int cz = z >> 4;
				if (cx != lastChunkX || cz != lastChunkZ) {
					lastChunkX = cx;
					lastChunkZ = cz;
					chunk = level.getChunkSource().getChunkNow(cx, cz);
				}
				if (chunk == null) {
					continue;
				}
				int roofY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
				for (int dy = -2; dy <= 2; dy++) {
					int y = origin.getY() + dy;
					if (roofY <= y + 1) {
						continue;
					}
					int dSq = dx * dx + dy * dy + dz * dz;
					if (dSq >= bestDistSq) {
						continue;
					}
					feet.set(x, y, z);
					head.set(x, y + 1, z);
					floor.set(x, y - 1, z);
					if (!chunk.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
							|| !chunk.getBlockState(head).getCollisionShape(level, head).isEmpty()
							|| chunk.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) {
						continue;
					}
					bestDistSq = dSq;
					best = new BlockPos3i(x, y, z);
					break;
				}
			}
		}
		return Optional.ofNullable(best);
	}

	/**
	 * Synchronous O(1) roof check using the live MOTION_BLOCKING heightmap (immune to async sky-light lag).
	 */
	private static boolean isUnderPhysicalRoof(ServerLevel level, int x, int feetY, int z) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > feetY + 1;
	}

	private static Optional<PointOfInterest> findNearbyPoi(
			CompanionEntity companion, ServerLevel level, BlockPos origin) {
		PointOfInterest best = null;
		int bestDistSq = Integer.MAX_VALUE;
		int minY = level.getMinY();
		int maxY = level.getMaxY();

		int minX = origin.getX() - POI_SCAN_RADIUS;
		int maxX = origin.getX() + POI_SCAN_RADIUS;
		int minZ = origin.getZ() - POI_SCAN_RADIUS;
		int maxZ = origin.getZ() + POI_SCAN_RADIUS;
		int yStart = Math.max(minY, origin.getY() - 1);
		int yEnd = Math.min(maxY, origin.getY() + 2);

		int nonAirChecks = 0;
		for (int cx = minX >> 4; cx <= maxX >> 4 && nonAirChecks < 256; cx++) {
			for (int cz = minZ >> 4; cz <= maxZ >> 4 && nonAirChecks < 256; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				int xFrom = Math.max(minX, cx << 4);
				int xTo = Math.min(maxX, (cx << 4) + 15);
				int zFrom = Math.max(minZ, cz << 4);
				int zTo = Math.min(maxZ, (cz << 4) + 15);

				for (int y = yStart; y <= yEnd && nonAirChecks < 256; y++) {
					int sectionIdx = chunk.getSectionIndex(y);
					LevelChunkSection[] sections = chunk.getSections();
					if (sectionIdx < 0 || sectionIdx >= sections.length) {
						continue;
					}
					LevelChunkSection section = sections[sectionIdx];
					if (section == null || section.hasOnlyAir()) {
						continue;
					}
					int dy = y - origin.getY();
					int localY = y & 15;
					for (int x = xFrom; x <= xTo && nonAirChecks < 256; x++) {
						int dx = x - origin.getX();
						int localX = x & 15;
						for (int z = zFrom; z <= zTo && nonAirChecks < 256; z++) {
							int dz = z - origin.getZ();
							int dSq = dx * dx + dy * dy + dz * dz;
							if (dSq < 2) {
								continue;
							}
							BlockState state = section.getBlockState(localX, localY, z & 15);
							if (state.isAir()) {
								continue;
							}
							nonAirChecks++;
							PointOfInterest.Kind kind = classifyPoi(state);
							if (kind != null) {
								if (kind == PointOfInterest.Kind.CHEST) {
									// Catalogue every nearby base chest's thematic categories on cache refresh
									WorldBaseAndVehicleService.inspectAndRememberChest(
											companion, level, new BlockPos(x, y, z));
								}
								if (dSq < bestDistSq) {
									bestDistSq = dSq;
									best = new PointOfInterest(kind, new BlockPos3i(x, y, z));
								}
							}
						}
					}
				}
			}
		}
		return Optional.ofNullable(best);
	}

	private static PointOfInterest.Kind classifyPoi(BlockState state) {
		if (state.isAir()) {
			return null;
		}
		if (state.is(BlockTags.CAMPFIRES)) {
			return PointOfInterest.Kind.CAMPFIRE;
		}
		if (state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.FURNACE)
				|| state.is(Blocks.BLAST_FURNACE) || state.is(Blocks.SMOKER) || state.is(Blocks.ANVIL)) {
			return PointOfInterest.Kind.WORKSTATION;
		}
		if (state.is(Blocks.CHEST) || state.is(Blocks.BARREL)) {
			return PointOfInterest.Kind.CHEST;
		}
		if (state.is(BlockTags.BEDS)) {
			return PointOfInterest.Kind.BED;
		}
		if (state.is(Blocks.NETHER_PORTAL)) {
			return PointOfInterest.Kind.NETHER_PORTAL;
		}
		if (state.is(BlockTags.FLOWERS)) {
			return PointOfInterest.Kind.FLOWER;
		}
		return null;
	}
}
