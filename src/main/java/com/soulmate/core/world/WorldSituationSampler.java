package com.soulmate.core.world;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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

		Optional<BlockPos3i> nearbyShelter = (raining && !underRoof)
				? findNearbyShelter(level, pos, owner.blockPosition())
				: Optional.empty();
		Optional<PointOfInterest> nearbyPoi = (!hostileNearOwner && ownerDistSq <= 100.0)
				? findNearbyPoi(level, pos)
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
		if (mob instanceof Creeper creeper) {
			boolean activelyThreatening = creeper.isIgnited()
					|| creeper.getSwellDir() > 0
					|| creeper.getTarget() == owner
					|| creeper.getTarget() == companion;
			if (!activelyThreatening && (owner.isCreative() || owner.isSpectator() || creeper.distanceToSqr(owner) > 16.0)) {
				return false;
			}
		}
		return true;
	}

	private static Optional<BlockPos3i> findNearbyShelter(ServerLevel level, BlockPos origin, BlockPos ownerPos) {
		BlockPos.MutableBlockPos feet = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos head = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos floor = new BlockPos.MutableBlockPos();
		BlockPos3i best = null;
		int bestDistSq = Integer.MAX_VALUE;

		for (int dx = -SHELTER_SCAN_RADIUS; dx <= SHELTER_SCAN_RADIUS; dx++) {
			for (int dz = -SHELTER_SCAN_RADIUS; dz <= SHELTER_SCAN_RADIUS; dz++) {
				int x = origin.getX() + dx;
				int z = origin.getZ() + dz;
				int ownerDx = x - ownerPos.getX();
				int ownerDz = z - ownerPos.getZ();
				if (ownerDx * ownerDx + ownerDz * ownerDz > 100) {
					continue;
				}
				for (int dy = -2; dy <= 2; dy++) {
					int y = origin.getY() + dy;
					if (!isUnderPhysicalRoof(level, x, y, z)) {
						continue;
					}
					feet.set(x, y, z);
					head.set(x, y + 1, z);
					floor.set(x, y - 1, z);
					if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
							|| !level.getBlockState(head).getCollisionShape(level, head).isEmpty()
							|| level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) {
						continue;
					}
					int dSq = dx * dx + dy * dy + dz * dz;
					if (dSq < bestDistSq) {
						bestDistSq = dSq;
						best = new BlockPos3i(x, y, z);
					}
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

	private static Optional<PointOfInterest> findNearbyPoi(ServerLevel level, BlockPos origin) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		PointOfInterest best = null;
		int bestDistSq = Integer.MAX_VALUE;

		for (int dy = -1; dy <= 2; dy++) {
			for (int dx = -POI_SCAN_RADIUS; dx <= POI_SCAN_RADIUS; dx++) {
				for (int dz = -POI_SCAN_RADIUS; dz <= POI_SCAN_RADIUS; dz++) {
					int dSq = dx * dx + dy * dy + dz * dz;
					if (dSq < 2 || dSq >= bestDistSq) {
						continue;
					}
					int x = origin.getX() + dx;
					int y = origin.getY() + dy;
					int z = origin.getZ() + dz;
					cursor.set(x, y, z);
					PointOfInterest.Kind kind = classifyPoi(level.getBlockState(cursor));
					if (kind != null) {
						bestDistSq = dSq;
						best = new PointOfInterest(kind, new BlockPos3i(x, y, z));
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
		if (state.is(BlockTags.FLOWERS)) {
			return PointOfInterest.Kind.FLOWER;
		}
		return null;
	}
}
