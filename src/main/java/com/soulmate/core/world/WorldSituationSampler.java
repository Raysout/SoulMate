package com.soulmate.core.world;

import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Lightweight, allocation-conscious world sampler building an immutable {@link WorldSituation}
 * for {@code SituationSensor}. Keeps combat threat checks strictly scoped around the owner.
 */
public final class WorldSituationSampler {
	public static final double OWNER_PROTECT_RADIUS = 8.0;
	private static final double OWNER_PROTECT_RADIUS_SQ = OWNER_PROTECT_RADIUS * OWNER_PROTECT_RADIUS;
	private static final double MOVING_SPEED_SQ = 0.0025;

	private WorldSituationSampler() {
	}

	public static WorldSituation sample(CompanionEntity companion, ServerLevel level, ServerPlayer owner) {
		long now = level.getGameTime();
		BlockPos pos = companion.blockPosition();
		boolean raining = level.isRainingAt(pos);
		boolean nightTime = level.isDarkOutside();
		int blockLight = level.getMaxLocalRawBrightness(pos);
		boolean underRoof = !level.canSeeSky(pos.above());

		if (owner == null || owner.level() != level || !owner.isAlive()) {
			return new WorldSituation(
					false,
					Double.MAX_VALUE,
					1.0f,
					OwnerActivity.UNKNOWN,
					raining,
					nightTime,
					blockLight,
					underRoof,
					false,
					Double.MAX_VALUE,
					now);
		}

		double ownerDistSq = companion.distanceToSqr(owner);
		float maxHp = Math.max(1.0f, owner.getMaxHealth());
		float healthRatio = Math.max(0.0f, Math.min(1.0f, owner.getHealth() / maxHp));
		OwnerActivity activity = classifyOwnerActivity(owner, healthRatio);

		double nearestThreatDistSq = findThreatNearOwnerDistSq(companion, level, owner);
		boolean hostileNearOwner = nearestThreatDistSq <= OWNER_PROTECT_RADIUS_SQ;

		return new WorldSituation(
				true,
				ownerDistSq,
				healthRatio,
				activity,
				raining,
				nightTime,
				blockLight,
				underRoof,
				hostileNearOwner,
				nearestThreatDistSq,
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
}
