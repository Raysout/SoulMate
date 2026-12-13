package com.soulmate.core.entity;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.ChestCategory;
import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.CompanionVitals;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.LongTermMemoryView;
import com.soulmate.api.mind.MemoryQueryFacade;
import com.soulmate.api.mind.MemoryStoreView;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.OwnerHeldCategory;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.Posture;
import com.soulmate.api.mind.SpatialMemoryView;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.view.BagControl;
import com.soulmate.api.view.BodyControl;
import com.soulmate.api.view.MindControl;
import com.soulmate.api.view.WorldControl;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.world.WorldBaseAndVehicleService;
import com.soulmate.core.world.WorldInteractionService;
import com.soulmate.core.world.WorldPerceptionService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Package-private factory building the domain sub-view adapters ({@link BodyControl}, {@link BagControl},
 * {@link WorldControl}, {@link MindControl}) for {@link CompanionEntityView}, keeping the main adapter lean.
 */
final class CompanionSubViews {
	private CompanionSubViews() {
	}

	static BodyControl createBodyControl(
			CompanionEntity entity, BodyControl base, Supplier<ServerPlayer> ownerResolver) {
		return new BodyControl() {
			@Override public double x() { return base.x(); }
			@Override public double y() { return base.y(); }
			@Override public double eyeY() { return base.eyeY(); }
			@Override public double z() { return base.z(); }
			@Override public int blockX() { return base.blockX(); }
			@Override public int blockY() { return base.blockY(); }
			@Override public int blockZ() { return base.blockZ(); }
			@Override public float health() { return base.health(); }
			@Override public float maxHealth() { return base.maxHealth(); }
			@Override public boolean isInWater() { return base.isInWater(); }
			@Override public void lookAt(double x, double y, double z) { base.lookAt(x, y, z); }
			@Override public boolean focusWorldAction(double x, double y, double z) { return base.focusWorldAction(x, y, z); }
			@Override public void swingHand() { base.swingHand(); }

			@Override
			public void setCrouching(boolean crouching) {
				entity.setShiftKeyDown(crouching);
				if (!entity.isInWater() && entity.getPose() != Pose.SWIMMING && !entity.isSleeping()) {
					entity.setPose(crouching ? Pose.CROUCHING : Pose.STANDING);
				}
			}

			@Override
			public void emitEmote(CompanionEmote emote) {
				if (entity.level() instanceof ServerLevel level) {
					entity.brain().bodyLanguage().triggerEmote(emote, level);
				}
			}

			@Override
			public void setPosture(Posture posture) {
				entity.brain().bodyLanguage().setPosture(posture);
			}

			@Override
			public void playGesture(Gesture gesture, int durationTicks) {
				entity.brain().bodyLanguage().playGesture(gesture, durationTicks);
			}

			@Override
			public void setExpressionMood(ExpressionMood mood) {
				entity.brain().bodyLanguage().setExpressionMood(mood);
			}

			@Override
			public ExpressionState expressionState() {
				return entity.brain().bodyLanguage().expressionState();
			}

			@Override
			public CompanionVitals vitals() {
				return entity.vitals().snapshot();
			}

			@Override
			public void addExhaustion(float amount) {
				entity.vitals().addExhaustion(amount);
			}

			@Override
			public void restoreFood(int nutrition, float saturation) {
				entity.vitals().consumeFood(nutrition, saturation);
			}

			@Override
			public void heal(float amount) {
				if (amount > 0.0f && entity.isAlive()) {
					entity.heal(amount);
				}
			}

			@Override
			public double horizontalSpeed() {
				return entity.getDeltaMovement().horizontalDistance();
			}

			@Override
			public boolean isSleeping() {
				return entity.isSleeping();
			}

			@Override
			public boolean startSleepingAt(int bedX, int bedY, int bedZ) {
				return entity.level() instanceof ServerLevel level
						&& WorldBaseAndVehicleService.startSleepingAt(entity, level, new BlockPos(bedX, bedY, bedZ));
			}

			@Override
			public void stopSleeping() {
				if (entity.isSleeping()) {
					entity.stopSleeping();
				}
			}

			@Override
			public boolean isRidingVehicle() {
				return entity.isPassenger();
			}

			@Override
			public boolean isOwnerRidingVehicle() {
				return WorldBaseAndVehicleService.isOwnerRidingCoopVehicle(ownerResolver.get());
			}

			@Override
			public Optional<BlockPos3i> findCoopVehiclePos() {
				return entity.level() instanceof ServerLevel level
						? WorldBaseAndVehicleService.findCoopVehiclePos(entity, level, ownerResolver.get())
						: Optional.empty();
			}

			@Override
			public boolean mountCoopVehicle() {
				return entity.level() instanceof ServerLevel level
						&& WorldBaseAndVehicleService.mountCoopVehicle(entity, level, ownerResolver.get());
			}

			@Override
			public void dismountVehicle() {
				if (entity.isPassenger()) {
					entity.stopRiding();
				}
			}
		};
	}

	static BagControl createBagControl(CompanionEntity entity, BagControl base) {
		return new BagControl() {
			@Override public boolean equipBestToolFor(int x, int y, int z) { return base.equipBestToolFor(x, y, z); }
			@Override public int pickupNearbyItems(double radius) { return base.pickupNearbyItems(radius); }
			@Override public int offerCollectedItemsToOwner(int maxStacks) { return base.offerCollectedItemsToOwner(maxStacks); }
			@Override public int transferMatchingItemsToOwner(String spec, int maxCount) { return base.transferMatchingItemsToOwner(spec, maxCount); }
			@Override public int itemCount() { return base.itemCount(); }
			@Override public int edibleCount() { return base.edibleCount(); }
			@Override public int placeableBlockCount() { return base.placeableBlockCount(); }
			@Override public boolean tryEatFood() { return base.tryEatFood(); }
			@Override public boolean equipBestArmor() { return entity.inventory().equipBestArmor(entity); }
			@Override public boolean preferRangedHunting() {
				return !entity.inventory().hasMeleeWeapon(entity)
						&& entity.inventory().hasRangedWeaponAndArrows(entity);
			}
			@Override public int occupiedSlotCount() { return entity.inventory().occupiedSlotCount(); }

			@Override
			public int depositSurplusToChest(int chestX, int chestY, int chestZ) {
				return entity.level() instanceof ServerLevel level
						? WorldBaseAndVehicleService.depositSurplusToChest(entity, level, new BlockPos(chestX, chestY, chestZ))
						: 0;
			}

			@Override
			public ChestCategory dominantSurplusCategory() {
				return WorldBaseAndVehicleService.dominantSurplusCategory(entity);
			}

			@Override
			public Optional<BlockPos3i> findChestWithHarvestTool(int targetX, int targetY, int targetZ) {
				return entity.level() instanceof ServerLevel level
						? WorldInteractionService.findChestWithHarvestTool(entity, level, new BlockPos(targetX, targetY, targetZ))
						: Optional.empty();
			}

			@Override
			public boolean takeHarvestToolFromChest(
					int chestX, int chestY, int chestZ, int targetX, int targetY, int targetZ) {
				return entity.level() instanceof ServerLevel level
						&& WorldInteractionService.takeHarvestToolFromChest(
								entity, level, new BlockPos(chestX, chestY, chestZ), new BlockPos(targetX, targetY, targetZ));
			}

			@Override
			public Optional<String> borrowHarvestToolFromChest(
					int chestX, int chestY, int chestZ, int targetX, int targetY, int targetZ) {
				return entity.level() instanceof ServerLevel level
						? com.soulmate.core.world.WorldChestToolService.borrowHarvestToolFromChest(
								entity, level, new BlockPos(chestX, chestY, chestZ), new BlockPos(targetX, targetY, targetZ))
						: Optional.empty();
			}

			@Override
			public boolean returnBorrowedToolToChest(int chestX, int chestY, int chestZ, String borrowedItemId) {
				return entity.level() instanceof ServerLevel level
						&& com.soulmate.core.world.WorldChestToolService.returnBorrowedToolToChest(
								entity, level, new BlockPos(chestX, chestY, chestZ), borrowedItemId);
			}

			@Override
			@SuppressWarnings("deprecation")
			public boolean tryAcquireHarvestToolFromBaseChest(int targetX, int targetY, int targetZ) {
				return entity.level() instanceof ServerLevel level
						&& WorldInteractionService.tryAcquireToolFromNearbyChest(entity, level, new BlockPos(targetX, targetY, targetZ));
			}
		};
	}

	static WorldControl createWorldControl(CompanionEntity entity, WorldControl base) {
		return new WorldControl() {
			@Override public boolean canHarvestBlock(int x, int y, int z) { return base.canHarvestBlock(x, y, z); }
			@Override public float destroyProgressPerTick(int x, int y, int z) { return base.destroyProgressPerTick(x, y, z); }
			@Override public void showBreakStage(int x, int y, int z, int stage) { base.showBreakStage(x, y, z, stage); }
			@Override public boolean breakBlockWithDrops(int x, int y, int z) { return base.breakBlockWithDrops(x, y, z); }
			@Override public boolean isBlockAirOrReplaceable(int x, int y, int z) { return base.isBlockAirOrReplaceable(x, y, z); }
			@Override public boolean hasLineOfSightToBlock(int x, int y, int z, boolean allowThroughLeaves) {
				return base.hasLineOfSightToBlock(x, y, z, allowThroughLeaves);
			}
			@Override public boolean harvestRipeCropAndReplant(int x, int y, int z) { return base.harvestRipeCropAndReplant(x, y, z); }
			@Override public boolean huntWildFoodTarget(int entityId) { return base.huntWildFoodTarget(entityId); }

			@Override
			public Optional<BlockPos3i> findNearestFreeBed(int radius) {
				return entity.level() instanceof ServerLevel level
						? WorldBaseAndVehicleService.findNearestFreeBed(entity, level, radius)
						: Optional.empty();
			}

			@Override
			public int effectiveExploreRadius() {
				return entity.level() instanceof ServerLevel level
						? WorldPerceptionService.effectiveExploreRadius(level)
						: 0;
			}

			@Override
			public long maxExploreTicks() {
				return SoulMateConfig.current().maxExploreSeconds() * 20L;
			}

			@Override
			public boolean isUnderOpenSky() {
				return !(entity.level() instanceof ServerLevel level)
						|| WorldPerceptionService.isUnderOpenSky(level, entity.blockPosition());
			}

			@Override
			public Optional<BlockPos3i> resolveExploreWaypoint(
					BlockPos3i origin, int offsetX, int offsetZ, boolean preferUnderground) {
				return entity.level() instanceof ServerLevel level
						? WorldPerceptionService.resolveExploreWaypoint(level, origin, offsetX, offsetZ, preferUnderground)
						: Optional.empty();
			}
		};
	}

	static MindControl createMindControl(CompanionEntity entity) {
		return new MindControl() {
			@Override public WorldSituation situation() { return entity.brain().situation(); }
			@Override public void updateSituation(WorldSituation situation) { entity.brain().updateSituation(situation); }
			@Override public MindState state() { return entity.mindState().snapshot(); }
			@Override public void adjustMood(float delta) { entity.mindState().adjustMood(delta); }
			@Override public void adjustTrust(float delta) { entity.mindState().adjustTrust(delta); }
			@Override public void adjustEnergy(float delta) { entity.mindState().adjustEnergy(delta); }
			@Override public EpisodicMemoryView memory() { return entity.brain().memory(); }
			@Override public void reportUtilityDebug(String summary) { entity.brain().setUtilityDebugSummary(summary); }
			@Override public void consumeOwnerCrouchGreeting() { entity.brain().bodyLanguage().consumeOwnerCrouchGreeting(); }
			@Override public SpatialMemoryView spatialMemory() { return entity.brain().spatialMemory(); }
			@Override public PersonalityProfile personality() { return entity.brain().personality(); }
			@Override public void driftPersonality(
					float dCuriosity, float dBravery, float dSociability, float dPlayfulness, float dCarefulness) {
				entity.brain().driftPersonality(dCuriosity, dBravery, dSociability, dPlayfulness, dCarefulness);
			}
			@Override public LongTermMemoryView longTermMemory() { return entity.brain().longTermMemory(); }
			@Override public MemoryStoreView memories() { return entity.brain().memoryStore(); }
			@Override public MemoryQueryFacade query() { return entity.brain().memoryQuery(); }
			@Override public long ownerAfkTicks() { return entity.brain().bodyLanguage().ownerTracker().afkTicks(); }
			@Override public OwnerHeldCategory ownerHeldCategory() { return entity.brain().bodyLanguage().ownerTracker().heldCategory(); }
			@Override public void publishEvent(BrainEvent event) { entity.brain().publishEvent(event); }
			@Override public CompanionStance stance() { return entity.stance(); }
			@Override public Optional<BlockPos3i> stayAnchor() { return entity.stayAnchor(); }

			@Override
			public void setStance(CompanionStance next) {
				BlockPos3i anchor = next == CompanionStance.STAY
						? new BlockPos3i(entity.getBlockX(), entity.getBlockY(), entity.getBlockZ())
						: null;
				entity.applyStance(next, anchor);
			}
		};
	}
}
