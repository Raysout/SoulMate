package com.soulmate.core.entity;

import com.soulmate.ai.pathing.AStarPathfinder;
import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BudgetedScanCursor;
import com.soulmate.api.bt.FoodTarget;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.api.skill.SkillXpSource;
import com.soulmate.api.tactical.TacticalContext;
import com.soulmate.api.tactical.TacticalPlan;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.view.BagControl;
import com.soulmate.api.view.BodyControl;
import com.soulmate.api.view.MindControl;
import com.soulmate.api.view.MotorControl;
import com.soulmate.api.view.OrderControl;
import com.soulmate.api.view.SocialControl;
import com.soulmate.api.view.WorldControl;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.skill.SkillEventBus;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.core.util.BudgetedBlockScanner;
import com.soulmate.core.world.ReflexPerceptionService;
import com.soulmate.core.world.WorldInteractionService;
import com.soulmate.core.world.WorldPerceptionService;
import com.soulmate.core.world.WorldSituationSampler;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Thin adapter exposing {@link CompanionEntity} through the pure {@link CompanionView} API contract.
 */
final class CompanionEntityView implements CompanionView {
	private final CompanionEntity entity;
	private final BodyControl bodyControl;
	private final MotorControl motorControl;
	private final WorldControl worldControl;
	private final BagControl bagControl;
	private final SocialControl socialControl;
	private final MindControl mindControl;
	private final OrderControl orderControl;

	CompanionEntityView(CompanionEntity entity) {
		this.entity = entity;
		BodyControl baseBody = new BodyControl() {
			@Override public double x() { return CompanionEntityView.this.x(); }
			@Override public double y() { return CompanionEntityView.this.y(); }
			@Override public double eyeY() { return CompanionEntityView.this.eyeY(); }
			@Override public double z() { return CompanionEntityView.this.z(); }
			@Override public int blockX() { return CompanionEntityView.this.blockX(); }
			@Override public int blockY() { return CompanionEntityView.this.blockY(); }
			@Override public int blockZ() { return CompanionEntityView.this.blockZ(); }
			@Override public float health() { return CompanionEntityView.this.health(); }
			@Override public float maxHealth() { return CompanionEntityView.this.maxHealth(); }
			@Override public boolean isInWater() { return CompanionEntityView.this.isInWater(); }
			public void lookAt(double x, double y, double z) { CompanionEntityView.this.lookAt(x, y, z); }
			public boolean focusWorldAction(double x, double y, double z) { return CompanionEntityView.this.focusWorldAction(x, y, z); }
			public void swingHand() { CompanionEntityView.this.swingHand(); }
		};
		WorldControl baseWorld = new WorldControl() {
			@Override public boolean canHarvestBlock(int x, int y, int z) { return CompanionEntityView.this.canHarvestBlock(x, y, z); }
			@Override public float destroyProgressPerTick(int x, int y, int z) { return CompanionEntityView.this.destroyProgressPerTick(x, y, z); }
			@Override public void showBreakStage(int x, int y, int z, int stage) { CompanionEntityView.this.showBreakStage(x, y, z, stage); }
			@Override public boolean breakBlockWithDrops(int x, int y, int z) { return CompanionEntityView.this.breakBlockWithDrops(x, y, z); }
			@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return CompanionEntityView.this.isBlockAirOrReplaceable(x, y, z); }
			@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) {
				return CompanionEntityView.this.hasLineOfSightToBlock(x, y, z, allowThroughLeaves);
			}
			@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return CompanionEntityView.this.harvestRipeCropAndReplant(x, y, z); }
			@Override public boolean huntWildFoodTarget(int entityId) { return CompanionEntityView.this.huntWildFoodTarget(entityId); }
		};
		BagControl baseBag = new BagControl() {
			@Override public boolean equipBestToolFor(int x, int y, int z) { return CompanionEntityView.this.equipBestToolFor(x, y, z); }
			@Override public int pickupNearbyItems(double radius) { return CompanionEntityView.this.pickupNearbyItems(radius); }
			@Override public int offerCollectedItemsToOwner(int maxStacks) { return CompanionEntityView.this.offerCollectedItemsToOwner(maxStacks); }
			@Override public int transferMatchingItemsToOwner(String itemOrTagSpec, int maxCount) {
				return CompanionEntityView.this.transferMatchingItemsToOwner(itemOrTagSpec, maxCount);
			}
			@Override public int itemCount() { return CompanionEntityView.this.inventoryItemCount(); }
			@Override public int edibleCount() { return CompanionEntityView.this.edibleItemCount(); }
			@Override public int placeableBlockCount() { return CompanionEntityView.this.countPlaceableBlocks(); }
			public boolean tryEatFood() { return CompanionEntityView.this.tryEatFood(); }
		};
		this.bodyControl = CompanionSubViews.createBodyControl(entity, baseBody, this::resolveOwner);
		this.motorControl = new MotorControl() {
			public boolean navigateToOwner(double speedModifier) { return CompanionEntityView.this.navigateToOwner(speedModifier); }
			@Override public PathStepStatus stepToBlock(
					int x, int y, int z, double reachDistance, double speedModifier,
					boolean requireLineOfSight, boolean allowThroughLeaves, boolean allowModifyTerrain) {
				return CompanionEntityView.this.stepAStarToBlock(
						x, y, z, reachDistance, speedModifier, requireLineOfSight, allowThroughLeaves, allowModifyTerrain);
			}
			public void stop() { CompanionEntityView.this.stopNavigation(); }
			public boolean isNavigating() { return CompanionEntityView.this.isNavigating(); }
			public boolean teleportNearOwner() { return CompanionEntityView.this.teleportNearOwner(); }
		};
		this.worldControl = CompanionSubViews.createWorldControl(entity, baseWorld);
		this.bagControl = CompanionSubViews.createBagControl(entity, baseBag);
		this.socialControl = new SocialControl() {
			public boolean isOwnerOnline() { return CompanionEntityView.this.isOwnerOnline(); }
			public boolean isOwnerInSameDimension() { return CompanionEntityView.this.isOwnerInSameDimension(); }
			@Override public boolean isOwnerInWater() { return CompanionEntityView.this.isOwnerInWater(); }
			public double ownerX() { return CompanionEntityView.this.ownerX(); }
			public double ownerY() { return CompanionEntityView.this.ownerY(); }
			public double ownerZ() { return CompanionEntityView.this.ownerZ(); }
			public double ownerEyeY() { return CompanionEntityView.this.ownerEyeY(); }
			public double distanceToOwnerSq() { return CompanionEntityView.this.distanceToOwnerSq(); }
			public void notifyOwner(String message) { CompanionEntityView.this.notifyOwner(message); }
			public void notifyOwnerLocalized(String translationKey, Object... args) {
				CompanionEntityView.this.notifyOwnerLocalized(translationKey, args);
			}
			public void playVoice(VoiceEvent event) { CompanionEntityView.this.playVoice(event); }
			public boolean assistOwnerAgainstHostiles(double radius) { return CompanionEntityView.this.assistOwnerAgainstHostiles(radius); }
		};
		this.mindControl = CompanionSubViews.createMindControl(entity);
		this.orderControl = new OrderControl() {
			public Optional<TaskInstance> activeTask() { return CompanionEntityView.this.activeTask(); }
			public boolean enqueueOrder(Identifier taskId, Map<String, String> params) {
				return CompanionEntityView.this.enqueueOrder(taskId, params);
			}
			public void completeActiveTask(String summary) { CompanionEntityView.this.completeActiveTask(summary); }
			public void failActiveTask(String reason) { CompanionEntityView.this.failActiveTask(reason); }
			public Optional<ActiveRequest> activeRequest() { return CompanionEntityView.this.activeRequest(); }
			public void completeActiveRequest(String summary) { CompanionEntityView.this.completeActiveRequest(summary); }
			public void failActiveRequest(String reason) { CompanionEntityView.this.failActiveRequest(reason); }
		};
	}

	@Override public BodyControl body() { return bodyControl; }
	@Override public MotorControl motor() { return motorControl; }
	@Override public WorldControl world() { return worldControl; }
	@Override public BagControl bag() { return bagControl; }
	@Override public SocialControl social() { return socialControl; }
	@Override public MindControl mind() { return mindControl; }
	@Override public OrderControl orders() { return orderControl; }
	@Override public SkillModifierQuery skills() { return entity.brain().skillModifiers(); }

	@Override public UUID companionUuid() { return entity.getUUID(); }
	@Override public UUID ownerUuid() { return entity.ownerUuid(); }
	@Override public int generationId() { return entity.generationId(); }
	@Override public double x() { return entity.getX(); }
	@Override public double y() { return entity.getY(); }
	@Override public double eyeY() { return entity.getEyeY(); }
	@Override public double z() { return entity.getZ(); }
	@Override public int blockX() { return entity.getBlockX(); }
	@Override public int blockY() { return entity.getBlockY(); }
	@Override public int blockZ() { return entity.getBlockZ(); }
	@Override public float health() { return entity.getHealth(); }
	@Override public float maxHealth() { return entity.getMaxHealth(); }

	private static final long DANGER_ESCAPE_COOLDOWN_TICKS = 40L;
	private long lastDangerEscapeTick = Long.MIN_VALUE;

	@Override
	public boolean isInImmediateDanger() {
		// Normal underwater breathing (<= 90 air) is handled smoothly by CompanionSwimController without cancelling tasks;
		// only treat drowning as a Survival emergency if trapped below critical air (< 30 ticks / 1 bubble).
		return entity.isInLava() || entity.isOnFire() || (entity.isInWater() && entity.getAirSupply() < 30);
	}

	@Override
	public boolean isInWater() {
		return entity.isInWater();
	}

	@Override
	public boolean isOwnerInWater() {
		ServerPlayer owner = resolveOwner();
		return owner != null && owner.isInWater();
	}

	@Override
	public boolean isOwnerRunning() {
		ServerPlayer owner = resolveOwner();
		return owner != null && (owner.isSprinting() || owner.getDeltaMovement().horizontalDistanceSqr() > 0.04);
	}

	@Override
	public boolean escapeDanger() {
		if (!(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		long now = level.getGameTime();
		if (lastDangerEscapeTick != Long.MIN_VALUE && now - lastDangerEscapeTick < DANGER_ESCAPE_COOLDOWN_TICKS) {
			return false;
		}
		BlockPos feet = entity.blockPosition();
		boolean inDirectHazard = entity.isInLava()
				|| (entity.isInWater() && entity.getAirSupply() < 30)
				|| !level.getFluidState(feet).isEmpty()
				|| com.soulmate.core.world.TerrainSafetyHelper.isHazardBlock(level.getBlockState(feet))
				|| com.soulmate.core.world.TerrainSafetyHelper.isHazardBlock(level.getBlockState(feet.below()));

		if (entity.isOnFire() && !inDirectHazard) {
			// Residual fire on dry land: steer toward nearby water instead of teleport-spamming
			Optional<BlockPos3i> water = com.soulmate.core.world.ReflexPerceptionService.findNearestWaterPos(entity, level, 8);
			if (water.isPresent()) {
				BlockPos3i w = water.get();
				stepAStarToBlock(w.x(), w.y(), w.z(), 1.2, 1.25, false, true, false);
				return false;
			}
			return false;
		}

		// Local escape first: preserves STAY stance and stayAnchor without teleporting to owner!
		Optional<net.minecraft.world.phys.Vec3> localSafe = WorldCompanionManager.findSafePosNear(level, feet, 8);
		if (localSafe.isPresent()) {
			net.minecraft.world.phys.Vec3 pos = localSafe.get();
			entity.snapTo(pos.x, pos.y, pos.z, entity.getYRot(), entity.getXRot());
			entity.getNavigation().stop();
			entity.navigationService().clear();
			lastDangerEscapeTick = now;
			return true;
		}

		// Fallback to owner ONLY when NOT in STAY mode and owner has a safe landing cell
		if (entity.stance() != com.soulmate.api.mind.CompanionStance.STAY && teleportNearOwner()) {
			lastDangerEscapeTick = now;
			return true;
		}
		return false;
	}

	public boolean tryEatFood() { return entity.inventory().tryConsumeBestFood(entity); }
	public boolean isOwnerOnline() { return resolveOwner() != null; }

		public boolean isOwnerInSameDimension() {
		ServerPlayer owner = resolveOwner();
		return owner != null && owner.level() == entity.level();
	}

	public double ownerX() { ServerPlayer o = resolveOwner(); return o != null ? o.getX() : entity.getX(); }
	public double ownerY() { ServerPlayer o = resolveOwner(); return o != null ? o.getY() : entity.getY(); }
	public double ownerZ() { ServerPlayer o = resolveOwner(); return o != null ? o.getZ() : entity.getZ(); }
	public double ownerEyeY() { ServerPlayer o = resolveOwner(); return o != null ? o.getEyeY() : entity.getEyeY(); }

		public double distanceToOwnerSq() {
		ServerPlayer owner = resolveOwner();
		if (owner == null || owner.level() != entity.level()) {
			return Double.POSITIVE_INFINITY;
		}
		return entity.distanceToSqr(owner);
	}

		public boolean navigateToOwner(double speedModifier) {
		ServerPlayer owner = resolveOwner();
		if (owner == null || !(entity.level() instanceof ServerLevel level) || owner.level() != level) {
			return false;
		}
		entity.clearLookTarget();
		entity.getNavigation().stop();
		// Stop radius 2.0 stays strictly below ReturnToOwnerNode's 2.8 delivery radius so delivery never deadlocks
		PathStepStatus status = entity.navigationService().stepNavigateToOwner(level, owner, 2.0, speedModifier);
		return status != PathStepStatus.UNREACHABLE;
	}

		public PathStepStatus stepAStarToBlock(
			int x,
			int y,
			int z,
			double reachDistance,
			double speedModifier,
			boolean requireLineOfSight,
			boolean allowThroughLeaves,
			boolean allowModifyTerrain) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return PathStepStatus.UNREACHABLE;
		}
		entity.clearLookTarget();
		entity.getNavigation().stop();
		AStarPathfinder.Goal goal = AStarPathfinder.Goal.blockReach(
				x, y, z, reachDistance, requireLineOfSight, allowThroughLeaves);
		return entity.navigationService().stepNavigateToGoal(level, goal, speedModifier, allowModifyTerrain);
	}

		public void stopNavigation() {
		entity.getNavigation().stop();
		entity.navigationService().clear();
	}

		public boolean isNavigating() {
		return entity.getNavigation().isInProgress() || entity.navigationService().isActive();
	}
	public void lookAt(double x, double y, double z) { entity.setSmoothLookTarget(x, y, z, 12L); }
		public boolean focusWorldAction(double x, double y, double z) {
		return entity.brain().gaze().focusAndAim(x, y, z, 10L, entity.level().getGameTime());
	}
	public void swingHand() { entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT); }

		public boolean teleportNearOwner() {
		ServerPlayer owner = resolveOwner();
		if (owner == null || !(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		return WorldCompanionManager.get(level.getServer()).teleportForFollow(owner);
	}

	@Override
	public boolean equipBestToolFor(int x, int y, int z) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		return entity.inventory().equipBestToolFor(entity, level.getBlockState(new BlockPos(x, y, z)));
	}

	@Override
	public boolean canHarvestBlock(int x, int y, int z) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		BlockPos pos = new BlockPos(x, y, z);
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0f) {
			return false;
		}
		return !state.requiresCorrectToolForDrops() || entity.getMainHandItem().isCorrectToolForDrops(state);
	}

	@Override
	public float destroyProgressPerTick(int x, int y, int z) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return 0.0f;
		}
		BlockPos pos = new BlockPos(x, y, z);
		BlockState state = level.getBlockState(pos);
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness < 0.0f) {
			return 0.0f;
		}
		if (hardness == 0.0f) {
			return 1.0f;
		}
		ItemStack tool = entity.getMainHandItem();
		float speed = Math.max(1.0f, tool.getDestroySpeed(state)) * entity.brain().skillModifiers().breakSpeedMultiplier();
		float divisor = (!state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state)) ? 30.0f : 100.0f;
		return speed / hardness / divisor;
	}

	@Override
	public void showBreakStage(int x, int y, int z, int stage) {
		if (entity.level() instanceof ServerLevel level) {
			level.destroyBlockProgress(entity.getId(), new BlockPos(x, y, z), stage);
		}
	}

	@Override
	public boolean breakBlockWithDrops(int x, int y, int z) {
		return entity.level() instanceof ServerLevel level
				&& WorldInteractionService.breakBlockWithDrops(entity, level, new BlockPos(x, y, z));
	}

	@Override
	public boolean isBlockAirOrReplaceable(int x, int y, int z) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return true;
		}
		BlockState state = level.getBlockState(new BlockPos(x, y, z));
		return state.isAir() || state.canBeReplaced();
	}

	@Override
	public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) {
		return entity.level() instanceof ServerLevel level
				&& WorldPerceptionService.hasLineOfSightToBlock(entity, level, new BlockPos(x, y, z), allowThroughLeaves);
	}

	@Override
	public Optional<BlockPos3i> stepScanNaturalLog(BudgetedScanCursor cursor, int budget) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return Optional.empty();
		}
		Optional<BlockPos3i> found = BudgetedBlockScanner.stepScan(
				level, cursor, budget, BudgetedBlockScanner::isNaturalTreeLog);
		return found.map(pos -> BudgetedBlockScanner.resolveLowestExposedTrunkLog(level, pos));
	}

	@Override
	public Optional<BlockPos3i> findAdjacentNaturalLog(BlockPos3i origin) {
		if (origin == null || !(entity.level() instanceof ServerLevel level)) {
			return Optional.empty();
		}
		// Check directly above first (continue climbing same trunk!), then cardinal/diagonal adjacent trunk logs
		BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
		int[][] offsets = {
				{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1},
				{1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1},
				{1, 0, 1}, {1, 0, -1}, {-1, 0, 1}, {-1, 0, -1}
		};
		for (int[] d : offsets) {
			check.set(origin.x() + d[0], origin.y() + d[1], origin.z() + d[2]);
			if (level.isLoaded(check) && BudgetedBlockScanner.isNaturalTreeLog(level, check)) {
				BlockPos3i raw = new BlockPos3i(check.getX(), check.getY(), check.getZ());
				return Optional.of(BudgetedBlockScanner.resolveLowestExposedTrunkLog(level, raw));
			}
		}
		return Optional.empty();
	}

	@Override
	public Optional<BlockPos3i> stepScanTargetBlock(BudgetedScanCursor cursor, String blockOrTagSpec, int budget) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return Optional.empty();
		}
		return BudgetedBlockScanner.stepScan(
				level, cursor, budget,
				(lvl, pos) -> {
					net.minecraft.world.level.block.state.BlockState st = lvl.getBlockState(pos);
					return BudgetedBlockScanner.matchesBlockOrTag(st, blockOrTagSpec)
							&& !com.soulmate.core.util.BuildingStructureGuard.isProtectedBuildingBlock(lvl, pos, st)
							&& WorldPerceptionService.isBlockExposed(lvl, pos);
				});
	}

	@Override
	public Optional<BlockPos3i> findAdjacentTargetBlock(BlockPos3i origin, String blockOrTagSpec) {
		if (origin == null || !(entity.level() instanceof ServerLevel level)) {
			return Optional.empty();
		}
		// Prioritize contiguous exposed matching blocks right next to the block just mined (vein/patch continuity!)
		BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
		BlockPos3i best = null;
		double bestScore = Double.POSITIVE_INFINITY;
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) {
						continue;
					}
					int manhattan = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
					if (manhattan > 2) {
						continue;
					}
					check.set(origin.x() + dx, origin.y() + dy, origin.z() + dz);
					if (!level.isLoaded(check)) {
						continue;
					}
					net.minecraft.world.level.block.state.BlockState checkState = level.getBlockState(check);
					if (!BudgetedBlockScanner.matchesBlockOrTag(checkState, blockOrTagSpec)
							|| com.soulmate.core.util.BuildingStructureGuard.isProtectedBuildingBlock(level, check, checkState)
							|| !WorldPerceptionService.isBlockExposed(level, check)) {
						continue;
					}
					boolean directFace = manhattan == 1;
					boolean visibleNow = WorldPerceptionService.hasLineOfSightToBlock(entity, level, check, false);
					double distSq = entity.distanceToSqr(check.getX() + 0.5, check.getY() + 0.5, check.getZ() + 0.5);
					double score = distSq + (directFace ? 0.0 : 4.0) + (visibleNow ? 0.0 : 9.0);
					if (score < bestScore) {
						bestScore = score;
						best = new BlockPos3i(check.getX(), check.getY(), check.getZ());
					}
				}
			}
		}
		return Optional.ofNullable(best);
	}

	@Override
	public Optional<FoodTarget> findSafeFoodTarget(double radius) {
		double effectiveRadius = radius + entity.brain().skillModifiers().scanRadiusBonus();
		return entity.level() instanceof ServerLevel level
				? WorldPerceptionService.findSafeFoodTarget(entity, level, effectiveRadius)
				: Optional.empty();
	}

	@Override
	public boolean harvestRipeCropAndReplant(int x, int y, int z) {
		return entity.level() instanceof ServerLevel level
				&& WorldInteractionService.harvestRipeCropAndReplant(entity, level, new BlockPos(x, y, z));
	}

	@Override
	public boolean huntWildFoodTarget(int entityId) {
		return entity.level() instanceof ServerLevel level
				&& WorldInteractionService.huntWildFoodTarget(entity, level, entityId);
	}

	@Override
	public Optional<BlockPos3i> findLivingEntityPos(int entityId) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return Optional.empty();
		}
		var target = level.getEntity(entityId);
		if (target == null || !target.isAlive() || target.isRemoved()) {
			return Optional.empty();
		}
		return Optional.of(new BlockPos3i(target.getBlockX(), target.getBlockY(), target.getBlockZ()));
	}

	@Override
	public int pickupNearbyItems(double radius) {
		return entity.level() instanceof ServerLevel level
				? WorldInteractionService.pickupNearbyItems(entity, level, radius)
				: 0;
	}

	@Override
	public int offerCollectedItemsToOwner(int maxStacks) {
		ServerPlayer owner = resolveOwner();
		return owner != null ? entity.inventory().transferCollectedToOwner(entity, owner, maxStacks) : 0;
	}

	@Override
	public Map<String, Integer> snapshotInventoryCounts() {
		return entity.inventory().snapshotItemCounts();
	}

	@Override
	public int offerGainedItemsToOwner(Map<String, Integer> beforeCounts, String optionalItemSpec) {
		ServerPlayer owner = resolveOwner();
		return owner != null
				? entity.inventory().transferGainedToOwner(entity, owner, beforeCounts, optionalItemSpec)
				: 0;
	}

	@Override public int inventoryItemCount() { return entity.inventory().countTotalItems(); }
	@Override public int edibleItemCount() { return entity.inventory().countEdibleItems(); }
	@Override public int countMatchingItems(String spec) { return entity.inventory().countMatchingItems(spec); }

	@Override
	public int transferMatchingItemsToOwner(String spec, int maxCount) {
		ServerPlayer owner = resolveOwner();
		return owner != null ? entity.inventory().transferMatchingToOwner(entity, owner, spec, maxCount) : 0;
	}

		public boolean assistOwnerAgainstHostiles(double radius) {
		ServerPlayer owner = resolveOwner();
		return owner != null && entity.level() instanceof ServerLevel level
				&& WorldInteractionService.assistOwnerAgainstHostiles(entity, level, owner, radius);
	}

	public Optional<TaskInstance> activeTask() { return entity.taskQueue().activeTask(); }

		public boolean enqueueOrder(Identifier taskId, Map<String, String> params) {
		return entity.enqueueOrderInternal(taskId, params);
	}

		public void completeActiveTask(String summary) {
		entity.taskQueue().completeActive(summary).ifPresent(done -> {
			long now = entity.level().getGameTime();
			entity.mindState().adjustMood(0.08f);
			entity.mindState().adjustTrust(1.0f);
			entity.brain().memory().record(MemoryEvent.of(
					MemoryEventType.TASK_COMPLETED,
					done.taskId().getPath(),
					now,
					5));
			entity.brain().publishEvent(new BrainEvent(
					MemoryEventType.TASK_COMPLETED, done.taskId().getPath(), now,
					new BlockPos3i(blockX(), blockY(), blockZ())));
			entity.brain().longTermMemory().recordTaskCompleted(done.taskId().getPath(), now);
			if (entity.mindState().snapshot().trust() >= 50.0f) {
				entity.brain().longTermMemory().recordMilestone("trusted_friend", "Reached 50+ trust", now);
			}
			SoulMateEvents.fireTaskCompleted(this, done);
			SkillEventBus.awardXp(entity, SkillXpSource.TASK_COMPLETED);
			playVoice(VoiceEvent.TASK_DONE);
			if (summary != null && !summary.isBlank()) {
				notifyOwner(summary);
			}
		});
	}

		public void failActiveTask(String reason) {
		entity.taskQueue().failActive(reason).ifPresent(failed -> {
			entity.mindState().adjustMood(-0.04f);
			long failTime = entity.level().getGameTime();
			entity.brain().memory().record(MemoryEvent.of(
					MemoryEventType.TASK_FAILED,
					failed.taskId().getPath(),
					failTime,
					4));
			entity.brain().publishEvent(new BrainEvent(
					MemoryEventType.TASK_FAILED, failed.taskId().getPath(), failTime,
					new BlockPos3i(blockX(), blockY(), blockZ())));
			SoulMateEvents.fireTaskFailed(this, failed);
			playVoice(VoiceEvent.DECLINE);
			if (reason != null && !reason.isBlank()) {
				notifyOwner(reason);
			}
		});
	}

	public Optional<ActiveRequest> activeRequest() { return entity.requestQueue().activeRequest(); }

		public void completeActiveRequest(String summary) {
		entity.requestQueue().completeActive(summary).ifPresent(done -> {
			SkillEventBus.awardXp(entity, SkillXpSource.REQUEST_COMPLETED);
			playVoice(VoiceEvent.TASK_DONE);
			if (summary != null && !summary.isBlank()) {
				notifyOwner(summary);
			}
		});
	}

		public void failActiveRequest(String reason) {
		entity.requestQueue().failActive(reason).ifPresent(failed -> {
			playVoice(VoiceEvent.DECLINE);
			if (reason != null && !reason.isBlank()) {
				notifyOwner(reason);
			}
		});
	}

		public void notifyOwner(String message) {
		ServerPlayer owner = resolveOwner();
		if (owner != null && message != null && !message.isBlank()) {
			owner.sendSystemMessage(Component.literal("[" + entity.profile().name() + "] " + message));
		}
	}

		public void notifyOwnerLocalized(String translationKey, Object... args) {
		ServerPlayer owner = resolveOwner();
		if (owner != null && translationKey != null && !translationKey.isBlank()) {
			owner.sendSystemMessage(Component.literal("[" + entity.profile().name() + "] ")
					.append(Component.translatable(translationKey, args)));
		}
	}

	public void playVoice(VoiceEvent event) { CompanionVoiceService.play(entity, event); }

	@Override
	public int countPlaceableBlocks() {
		return entity.inventory().countPlaceableBlocks(entity);
	}

	@Override
	public boolean isStandingOnOwnScaffold() {
		return entity.level() instanceof ServerLevel level
				&& entity.navigationService().scaffolds().isStandingOnOwnScaffold(entity.blockPosition(), level.getGameTime());
	}

	@Override
	public Optional<BlockPos3i> findSafeScaffoldSourceBlock(int radius) {
		return entity.level() instanceof ServerLevel level
				? WorldPerceptionService.findSafeScaffoldSourceBlock(entity, level, radius)
				: Optional.empty();
	}

	@Override
	public Optional<TacticalPlan> consultTacticalAdvisors(BlockPos3i goalTarget) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return Optional.empty();
		}
		TacticalContext ctx = new TacticalContext(
				this,
				goalTarget,
				countPlaceableBlocks(),
				isStandingOnOwnScaffold(),
				level.getGameTime());
		Optional<TacticalPlan> plan = SoulMateRegistriesImpl.instance().tacticalAdvisors().advise(ctx);
		plan.ifPresent(p -> entity.navigationService().setLastTacticalNote(p.reason()));
		return plan;
	}

	@Override
	public List<BlockPos3i> collectConnectedTreeLogs(BlockPos3i origin, int maxLogs) {
		return entity.level() instanceof ServerLevel level
				? WorldPerceptionService.collectConnectedTreeLogs(level, origin, maxLogs)
				: List.of();
	}

	@Override
	public Optional<BlockPos3i> findNearestCollectibleDrop(
			double radius, String optionalItemSpec, Set<BlockPos3i> excluded) {
		double effectiveRadius = radius + entity.brain().skillModifiers().scanRadiusBonus();
		return entity.level() instanceof ServerLevel level
				? WorldPerceptionService.findNearestCollectibleDrop(entity, level, effectiveRadius, optionalItemSpec, excluded)
				: Optional.empty();
	}

	@Override
	public boolean isOnFire() {
		return entity.isOnFire();
	}

	@Override
	public Optional<BlockPos3i> findNearestWaterPos(int radius) {
		return entity.level() instanceof ServerLevel level
				? ReflexPerceptionService.findNearestWaterPos(entity, level, radius)
				: Optional.empty();
	}

	@Override
	public boolean isBlockingOwnerBuildAim() {
		ServerPlayer owner = resolveOwner();
		return owner != null && entity.level() instanceof ServerLevel level
				&& ReflexPerceptionService.isBlockingOwnerBuildAim(entity, level, owner);
	}

	@Override
	public Optional<BlockPos3i> findSafeSidestepPos() {
		return entity.level() instanceof ServerLevel level
				? ReflexPerceptionService.findSafeSidestepPos(entity, level, resolveOwner())
				: Optional.empty();
	}

	@Override
	public boolean isEnclosedInPitOrBox() {
		return entity.level() instanceof ServerLevel level
				&& ReflexPerceptionService.isEnclosedInPitOrBox(entity, level);
	}

	@Override
	public void recordTacticalNote(String note) {
		entity.navigationService().setLastTacticalNote(note);
	}

	@Override
	public WorldSituation sampleWorldSituation() {
		if (!(entity.level() instanceof ServerLevel level)) {
			return WorldSituation.EMPTY;
		}
		return WorldSituationSampler.sample(entity, level, resolveOwner());
	}

	private ServerPlayer resolveOwner() {
		UUID ownerId = entity.ownerUuid();
		if (ownerId == null || !(entity.level() instanceof ServerLevel serverLevel)) {
			return null;
		}
		return serverLevel.getServer().getPlayerList().getPlayer(ownerId);
	}
}
