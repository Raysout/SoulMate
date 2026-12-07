package com.soulmate.core.world;

import com.soulmate.ai.pathing.AStarPathfinder;
import com.soulmate.ai.tactical.ThreatEvaluator;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.core.brain.GazeController;
import com.soulmate.core.component.ItemPolicy;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Optional;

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
		Mob primary = threats.get(0);
		double bestScore = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < threats.size(); i++) {
			Mob candidate = threats.get(i);
			boolean isCreeper = candidate instanceof Creeper;
			boolean swelling = isCreeper && (((Creeper) candidate).getSwellDir() > 0 || ((Creeper) candidate).isIgnited());
			boolean targetingOwner = candidate.getTarget() == owner || owner.getLastHurtByMob() == candidate;
			boolean isRanged = candidate instanceof RangedAttackMob;
			double score = ThreatEvaluator.score(new ThreatEvaluator.ThreatSnapshot(
					candidate.getId(),
					owner.distanceToSqr(candidate),
					entity.distanceToSqr(candidate),
					targetingOwner,
					swelling,
					isCreeper,
					isRanged));
			if (score > bestScore) {
				bestScore = score;
				primary = candidate;
			}
		}

		boolean hasShield = entity.getOffhandItem().is(Items.SHIELD);
		long now = level.getGameTime();
		// Creeper safety rule: if a Creeper is about to explode (swelling/ignited), raise shield,
		// keep gaze locked onto the Creeper (so the shield faces the blast!), and retreat via 3D A* to a hazard-free cell.
		if (primary instanceof Creeper creeper && (creeper.getSwellDir() > 0 || creeper.isIgnited())) {
			if (hasShield && !entity.isUsingItem()) {
				entity.startUsingItem(InteractionHand.OFF_HAND);
			}
			entity.brain().gaze().request(
					GazeController.Priority.INTERACT_AND_TOSS,
					creeper.getX(), creeper.getEyeY(), creeper.getZ(), 6L, now);
			retreatFromThreatSafe(entity, level, creeper, 6.5);
			entity.navigationService().setLastTacticalNote("creeper_shield_retreat");
			return true;
		}

		entity.inventory().equipBestWeapon(entity);
		double distSq = entity.distanceToSqr(primary);
		if (distSq <= 10.24) {
			if (entity.isUsingItem()) {
				entity.stopUsingItem();
			}
			entity.navigationService().clear();
			entity.getNavigation().stop();
			boolean aimed = entity.brain().gaze().focusAndAim(
					primary.getX(), primary.getEyeY(), primary.getZ(), 8L, now);
			if (!aimed) {
				return true;
			}
			entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			ItemStack weapon = entity.getMainHandItem();
			float damage = Math.max(2.5f, ItemPolicy.weaponAttackDamage(weapon));
			var damageSource = level.damageSources().mobAttack(entity);
			boolean hit = primary.hurtServer(level, damageSource, damage);
			if (hit && weapon.isDamageableItem()) {
				weapon.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
			}
			// Hit-and-run against Creepers: knock back strongly and step back via safe 3D A* so it can't ignite!
			if (primary instanceof Creeper) {
				double dx = entity.getX() - primary.getX();
				double dz = entity.getZ() - primary.getZ();
				if (hit) {
					primary.knockback(0.65, dx, dz, damageSource, damage);
				}
				retreatFromThreatSafe(entity, level, primary, 3.8);
			}
		} else {
			if (primary instanceof RangedAttackMob) {
				if (hasShield && !entity.isUsingItem()) {
					entity.startUsingItem(InteractionHand.OFF_HAND);
				}
				// Lock gaze on ranged attacker while strafing so raised offhand shield faces incoming arrows
				entity.brain().gaze().request(
						GazeController.Priority.INTERACT_AND_TOSS,
						primary.getX(), primary.getEyeY(), primary.getZ(), 4L, now);
				double[] weave = ThreatEvaluator.computeStrafeApproach(
						entity.getX(), entity.getZ(), primary.getX(), primary.getZ(), now);
				BlockPos3i strafeCell = findSafeCombatCell(
						level, Mth.floor(weave[0]), primary.getBlockY(), Mth.floor(weave[1]))
						.orElse(new BlockPos3i(primary.getBlockX(), primary.getBlockY(), primary.getBlockZ()));
				entity.navigationService().stepNavigateToGoal(
						level,
						AStarPathfinder.Goal.near(strafeCell.x(), strafeCell.y(), strafeCell.z(), 1.3),
						1.22,
						false);
			} else {
				if (entity.isUsingItem()) {
					entity.stopUsingItem();
				}
				entity.navigationService().stepNavigateToGoal(
						level,
						AStarPathfinder.Goal.near(primary.getBlockX(), primary.getBlockY(), primary.getBlockZ(), 2.2),
						1.18,
						false);
			}
		}
		return true;
	}

	private static final double[] RETREAT_ANGLE_OFFSETS = {0.0, 0.55, -0.55, 1.10, -1.10};

	private static void retreatFromThreatSafe(
			CompanionEntity entity, ServerLevel level, Mob threat, double retreatDistance) {
		double dx = entity.getX() - threat.getX();
		double dz = entity.getZ() - threat.getZ();
		double baseAngle = (dx * dx + dz * dz < 1e-4) ? 0.0 : Math.atan2(dz, dx);
		int baseY = entity.getBlockY();

		BlockPos3i safeTarget = null;
		for (double offset : RETREAT_ANGLE_OFFSETS) {
			double angle = baseAngle + offset;
			int tx = Mth.floor(entity.getX() + Math.cos(angle) * retreatDistance);
			int tz = Mth.floor(entity.getZ() + Math.sin(angle) * retreatDistance);
			Optional<BlockPos3i> candidate = findSafeCombatCell(level, tx, baseY, tz);
			if (candidate.isPresent()) {
				safeTarget = candidate.get();
				break;
			}
		}
		if (safeTarget != null) {
			entity.navigationService().stepNavigateToGoal(
					level,
					AStarPathfinder.Goal.near(safeTarget.x(), safeTarget.y(), safeTarget.z(), 1.1),
					1.26,
					false);
		}
	}

	private static Optional<BlockPos3i> findSafeCombatCell(ServerLevel level, int x, int baseY, int z) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dy = 2; dy >= -2; dy--) {
			int y = baseY + dy;
			if (!level.isLoaded(p.set(x, y, z))) {
				continue;
			}
			BlockState feet = level.getBlockState(p.set(x, y, z));
			BlockState head = level.getBlockState(p.set(x, y + 1, z));
			BlockState floor = level.getBlockState(p.set(x, y - 1, z));
			if (!feet.getCollisionShape(level, p.set(x, y, z)).isEmpty()
					|| !head.getCollisionShape(level, p.set(x, y + 1, z)).isEmpty()
					|| floor.getCollisionShape(level, p.set(x, y - 1, z)).isEmpty()) {
				continue;
			}
			if (isCombatHazard(feet) || isCombatHazard(head) || isCombatHazard(floor)) {
				continue;
			}
			return Optional.of(new BlockPos3i(x, y, z));
		}
		return Optional.empty();
	}

	private static boolean isCombatHazard(BlockState state) {
		if (state.getFluidState().is(FluidTags.LAVA)) {
			return true;
		}
		Block block = state.getBlock();
		return block instanceof FireBlock
				|| block instanceof MagmaBlock
				|| block instanceof CactusBlock
				|| block instanceof SweetBerryBushBlock
				|| block instanceof CampfireBlock
				|| block instanceof PowderSnowBlock;
	}

	private static final double CHEST_PHYSICAL_REACH_SQ = 4.5 * 4.5;

	/**
	 * Physically honest Mini-GOAP step 1: locates a remembered base chest (up to 16 blocks) or local unlocked
	 * container (within 6 blocks) holding a valid harvest tool for {@code targetPos}, WITHOUT moving any items yet.
	 */
	public static Optional<BlockPos3i> findChestWithHarvestTool(
			CompanionEntity entity, ServerLevel level, BlockPos targetPos) {
		BlockState targetState = level.getBlockState(targetPos);
		if (targetState.isAir()) {
			return Optional.empty();
		}
		var knownChest = entity.brain().spatialMemory().anchorOf(PointOfInterest.Kind.CHEST);
		if (knownChest.isPresent()) {
			BlockPos3i c = knownChest.get();
			BlockPos chestPos = new BlockPos(c.x(), c.y(), c.z());
			if (entity.distanceToSqr(chestPos.getX() + 0.5, chestPos.getY() + 0.5, chestPos.getZ() + 0.5) <= 256.0
					&& findBestToolSlot(level, chestPos, targetState) >= 0) {
				return Optional.of(c);
			}
		}
		BlockPos origin = entity.blockPosition();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dy = -2; dy <= 2; dy++) {
			for (int dx = -6; dx <= 6; dx++) {
				for (int dz = -6; dz <= 6; dz++) {
					cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
					if (level.isLoaded(cursor) && findBestToolSlot(level, cursor, targetState) >= 0) {
						BlockPos3i found = new BlockPos3i(cursor.getX(), cursor.getY(), cursor.getZ());
						entity.brain().spatialMemory().rememberAnchor(
								PointOfInterest.Kind.CHEST, found, level.getGameTime());
						return Optional.of(found);
					}
				}
			}
		}
		return Optional.empty();
	}

	/**
	 * Physically honest Mini-GOAP step 2: once standing within physical reach ({@code <= 4.5} blocks) of
	 * {@code containerPos}, opens it, borrows the best matching tool for {@code targetPos}, and equips it.
	 */
	public static boolean takeHarvestToolFromChest(
			CompanionEntity entity, ServerLevel level, BlockPos containerPos, BlockPos targetPos) {
		if (entity.distanceToSqr(containerPos.getX() + 0.5, containerPos.getY() + 0.5, containerPos.getZ() + 0.5)
				> CHEST_PHYSICAL_REACH_SQ) {
			return false;
		}
		BlockState targetState = level.getBlockState(targetPos);
		if (targetState.isAir()) {
			return false;
		}
		return tryPullBestToolFromContainer(entity, level, containerPos, targetState);
	}

	/**
	 * Legacy convenience wrapper: only succeeds if a matching container is already within physical reach.
	 */
	public static boolean tryAcquireToolFromNearbyChest(
			CompanionEntity entity, ServerLevel level, BlockPos targetPos) {
		Optional<BlockPos3i> chest = findChestWithHarvestTool(entity, level, targetPos);
		return chest.isPresent()
				&& takeHarvestToolFromChest(
						entity, level, new BlockPos(chest.get().x(), chest.get().y(), chest.get().z()), targetPos);
	}

	private static int findBestToolSlot(ServerLevel level, BlockPos containerPos, BlockState targetState) {
		if (!level.isLoaded(containerPos) || !(level.getBlockEntity(containerPos) instanceof Container container)) {
			return -1;
		}
		int bestSlot = -1;
		float bestScore = 0.0f;
		int size = container.getContainerSize();
		for (int i = 0; i < size; i++) {
			ItemStack stack = container.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (targetState.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(targetState)) {
				continue;
			}
			float score = ItemPolicy.scoreTool(stack, targetState);
			if (score > bestScore && score > 1.5f) {
				bestScore = score;
				bestSlot = i;
			}
		}
		return bestSlot;
	}

	private static boolean tryPullBestToolFromContainer(
			CompanionEntity entity, ServerLevel level, BlockPos containerPos, BlockState targetState) {
		int bestSlot = findBestToolSlot(level, containerPos, targetState);
		if (bestSlot < 0 || !(level.getBlockEntity(containerPos) instanceof Container container)) {
			return false;
		}
		ItemStack taken = container.removeItem(bestSlot, 1);
		if (taken.isEmpty()) {
			return false;
		}
		container.setChanged();
		ItemStack leftover = entity.inventory().addItem(taken);
		if (!leftover.isEmpty()) {
			// Bag completely full: swap directly with current main hand
			ItemStack oldMain = entity.getMainHandItem();
			entity.setItemSlot(EquipmentSlot.MAINHAND, leftover);
			if (!oldMain.isEmpty()) {
				container.setItem(bestSlot, oldMain);
				container.setChanged();
			}
		} else {
			entity.inventory().equipBestToolFor(entity, targetState);
		}
		entity.navigationService().setLastTacticalNote("acquired_tool_from_chest");
		level.playSound(null, containerPos, SoundEvents.CHEST_OPEN, SoundSource.NEUTRAL, 0.45f, 1.05f);
		return true;
	}
}
