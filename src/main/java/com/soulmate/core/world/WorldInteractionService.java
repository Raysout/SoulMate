package com.soulmate.core.world;

import com.soulmate.core.brain.GazeController;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * World-mutating actuator service for the companion: honest block harvesting, physical item pickup,
 * parabolic item tossing toward the owner, crop replanting, hunting, and combat assistance.
 */
public final class WorldInteractionService {
	public static final int SELF_THROWN_IGNORE_TICKS = 200;

	private WorldInteractionService() {
	}

	public static boolean breakBlockWithDrops(CompanionEntity entity, ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return false;
		}
		entity.brain().gaze().request(
				GazeController.Priority.WORLD_ACTION,
				pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4L, level.getGameTime());
		ItemStack tool = entity.getMainHandItem();
		Block.dropResources(state, level, pos, level.getBlockEntity(pos), entity, tool);
		boolean removed = level.removeBlock(pos, false);
		level.levelEvent(2001, pos, Block.getId(state));
		if (removed && tool.isDamageableItem()) {
			tool.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
		}
		return removed;
	}

	public static int pickupNearbyItems(CompanionEntity entity, ServerLevel level, double radius) {
		return pickupNearbyItems(entity, level, radius, false);
	}

	public static int pickupNearbyItems(
			CompanionEntity entity, ServerLevel level, double radius, boolean respectPickupDelay) {
		double yInflate = Math.min(2.0, Math.max(1.2, radius));
		AABB box = entity.getBoundingBox().inflate(radius, yInflate, radius);
		List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, box, ItemEntity::isAlive);
		int pickedCount = 0;
		for (int i = 0; i < drops.size(); i++) {
			ItemEntity itemEntity = drops.get(i);
			if (respectPickupDelay && itemEntity.hasPickUpDelay()) {
				continue;
			}
			if (itemEntity.getOwner() == entity && itemEntity.getAge() < SELF_THROWN_IGNORE_TICKS) {
				continue;
			}
			ItemStack stack = itemEntity.getItem();
			int before = stack.getCount();
			ItemStack remainder = entity.inventory().addItem(stack);
			int taken = before - remainder.getCount();
			if (taken > 0) {
				pickedCount += taken;
				entity.take(itemEntity, taken);
				level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
						SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.25f,
						((entity.getRandom().nextFloat() - entity.getRandom().nextFloat()) * 0.7f + 1.0f) * 2.0f);
				if (remainder.isEmpty()) {
					itemEntity.discard();
				} else {
					itemEntity.setItem(remainder);
				}
			}
		}
		return pickedCount;
	}

	/**
	 * Physically tosses an item stack in a visible parabolic arc from the companion toward the owner.
	 */
	public static void tossStackTowardOwner(CompanionEntity companion, ServerPlayer owner, ItemStack stack) {
		if (stack == null || stack.isEmpty() || !(companion.level() instanceof ServerLevel level)) {
			return;
		}
		double startX = companion.getX();
		double startY = companion.getEyeY() - 0.30;
		double startZ = companion.getZ();
		double dx = owner.getX() - startX;
		double dz = owner.getZ() - startZ;
		double dy = (owner.getY() + 0.85) - startY;
		double horiz = Math.hypot(dx, dz);

		double vx = 0.0;
		double vz = 0.0;
		if (horiz > 0.15) {
			double speed = Mth.clamp(horiz * 0.11, 0.11, 0.34);
			vx = (dx / horiz) * speed;
			vz = (dz / horiz) * speed;
		}
		double vy = Mth.clamp(0.14 + Math.max(0.0, dy) * 0.10 + horiz * 0.012, 0.12, 0.40);

		ItemEntity drop = new ItemEntity(level, startX, startY, startZ, stack.copy());
		drop.setDeltaMovement(vx, vy, vz);
		drop.setThrower(companion);
		drop.setPickUpDelay(6);
		level.addFreshEntity(drop);

		companion.brain().gaze().request(
				GazeController.Priority.INTERACT_AND_TOSS,
				owner.getX(), owner.getEyeY(), owner.getZ(), 20L, level.getGameTime());
		companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
	}

	public static boolean harvestRipeCropAndReplant(CompanionEntity entity, ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) {
			return false;
		}
		entity.brain().gaze().request(
				GazeController.Priority.WORLD_ACTION,
				pos.getX() + 0.5, pos.getY() + 0.35, pos.getZ() + 0.5, 8L, level.getGameTime());
		Block.dropResources(state, level, pos, null, entity, ItemStack.EMPTY);
		level.setBlock(pos, crop.getStateForAge(0), Block.UPDATE_ALL);
		entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		return true;
	}

	public static boolean huntWildFoodTarget(CompanionEntity entity, ServerLevel level, int entityId) {
		Entity target = level.getEntity(entityId);
		if (!(target instanceof Animal animal) || !WorldPerceptionService.isSafeWildFoodAnimal(level, animal)) {
			return false;
		}
		if (entity.distanceToSqr(animal) > 11.56) {
			return false;
		}
		entity.inventory().equipBestWeapon(entity);
		long now = level.getGameTime();
		if (!entity.brain().gaze().focusAndAim(animal.getX(), animal.getEyeY(), animal.getZ(), 8L, now)) {
			return false;
		}
		entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		ItemStack weapon = entity.getMainHandItem();
		float damage = Math.max(5.0f, ItemPolicy.weaponAttackDamage(weapon));
		boolean hit = animal.hurtServer(level, level.damageSources().mobAttack(entity), damage);
		if (hit && weapon.isDamageableItem()) {
			weapon.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
		}
		return hit;
	}

	public static boolean assistOwnerAgainstHostiles(
			CompanionEntity entity, ServerLevel level, ServerPlayer owner, double radius) {
		AABB box = owner.getBoundingBox().inflate(radius, 4.0, radius);
		List<Mob> threats = level.getEntitiesOfClass(Mob.class, box,
				mob -> mob.isAlive()
						&& mob != entity
						&& (mob instanceof Enemy || mob.getTarget() == owner)
						&& WorldSituationSampler.shouldDefendAgainst(entity, owner, mob));
		if (threats.isEmpty()) {
			return false;
		}
		Mob closest = threats.get(0);
		double bestDist = owner.distanceToSqr(closest);
		for (int i = 1; i < threats.size(); i++) {
			double d = owner.distanceToSqr(threats.get(i));
			if (d < bestDist) {
				bestDist = d;
				closest = threats.get(i);
			}
		}

		// Creeper safety rule: if a Creeper is about to explode (swelling/ignited), immediately sprint away
		// to defuse its detonation instead of standing point-blank and blowing up!
		if (closest instanceof Creeper creeper && (creeper.getSwellDir() > 0 || creeper.isIgnited())) {
			retreatFromThreat(entity, creeper, 6.5);
			return true;
		}

		entity.inventory().equipBestWeapon(entity);
		double distSq = entity.distanceToSqr(closest);
		if (distSq <= 10.24) {
			entity.getNavigation().stop();
			long now = level.getGameTime();
			boolean aimed = entity.brain().gaze().focusAndAim(
					closest.getX(), closest.getEyeY(), closest.getZ(), 8L, now);
			if (!aimed) {
				return true;
			}
			entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			ItemStack weapon = entity.getMainHandItem();
			float damage = Math.max(2.5f, ItemPolicy.weaponAttackDamage(weapon));
			var damageSource = level.damageSources().mobAttack(entity);
			boolean hit = closest.hurtServer(level, damageSource, damage);
			if (hit && weapon.isDamageableItem()) {
				weapon.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
			}
			// Hit-and-run against Creepers: knock back strongly and step back immediately so it can't ignite!
			if (closest instanceof Creeper) {
				double dx = entity.getX() - closest.getX();
				double dz = entity.getZ() - closest.getZ();
				if (hit) {
					closest.knockback(0.65, dx, dz, damageSource, damage);
				}
				retreatFromThreat(entity, closest, 3.8);
			}
		} else {
			entity.clearLookTarget();
			entity.getNavigation().moveTo(closest, 1.15);
		}
		return true;
	}

	private static void retreatFromThreat(CompanionEntity entity, Mob threat, double retreatDistance) {
		double dx = entity.getX() - threat.getX();
		double dz = entity.getZ() - threat.getZ();
		double horiz = Math.hypot(dx, dz);
		if (horiz < 1e-3) {
			dx = 1.0;
			dz = 0.0;
			horiz = 1.0;
		}
		double targetX = entity.getX() + (dx / horiz) * retreatDistance;
		double targetZ = entity.getZ() + (dz / horiz) * retreatDistance;
		entity.clearLookTarget();
		entity.getNavigation().moveTo(targetX, entity.getY(), targetZ, 1.20);
	}
}
