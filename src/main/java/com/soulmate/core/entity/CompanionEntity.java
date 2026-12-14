package com.soulmate.core.entity;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.ai.mind.OwnerPreferenceMemory;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.ai.mind.impulse.StayNearAnchorImpulse;
import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.request.RequestContext;
import com.soulmate.api.request.RequestInstance;
import com.soulmate.api.request.RequestResult;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.config.SoulMateConfig;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.brain.CompanionBrain;
import com.soulmate.core.brain.GazeController;
import com.soulmate.core.component.CompanionInventoryContainer;
import com.soulmate.core.component.BrainMemoryCodecs;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.component.MindStateComponent;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.component.RequestQueueComponent;
import com.soulmate.core.component.TaskQueueComponent;
import com.soulmate.core.component.VitalsComponent;
import com.soulmate.core.menu.CompanionEquipmentMenu;
import com.soulmate.core.pathing.CompanionNavigationService;
import com.soulmate.core.skill.SkillComponent;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Thin Entity shell for the SoulMate companion.
 * Delegates all decision-making to {@link BehaviorTreeRunner} and persistence lifecycle to {@link WorldCompanionManager}.
 */
public final class CompanionEntity extends PathfinderMob {
	private static final String KEY_OWNER_UUID = "OwnerUuid";
	private static final String KEY_GENERATION_ID = "GenerationId";
	private static final String KEY_PROFILE = "Profile";
	private static final String KEY_INVENTORY = "Inventory";
	private static final String KEY_MIND_STATE = "MindState";
	private static final String KEY_VITALS = "Vitals";
	private static final String KEY_STANCE = "Stance";
	private static final String KEY_STAY_ANCHOR = "StayAnchor";
	private static final String KEY_PERSONALITY = "Personality";
	private static final String KEY_SPATIAL_MEMORY = "SpatialMemory";
	private static final String KEY_LONG_TERM_MEMORY = "LongTermMemory";
	private static final String KEY_MEMORY_MODULES = "MemoryModules";
	private static final String KEY_TASK_QUEUE = "TaskQueue";
	private static final int POSITION_SYNC_INTERVAL_TICKS = 40;
	private static final EntityDataAccessor<Integer> DATA_EXPRESSION_PACKED =
			SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<String> DATA_OWNER_UUID =
			SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.STRING);
	private static final EntityDimensions SWIMMING_DIMENSIONS =
			EntityDimensions.scalable(0.6f, 0.6f).withEyeHeight(0.4f);

	private UUID ownerUuid;
	private int generationId = 1;
	private ProfileComponent profile = ProfileComponent.DEFAULT_UNCONFIGURED;
	private final InventoryComponent inventory = new InventoryComponent();
	private final MindStateComponent mindState = new MindStateComponent();
	private final VitalsComponent vitals = new VitalsComponent();
	private CompanionStance stance = CompanionStance.FOLLOW;
	private BlockPos3i stayAnchor = null;
	private final TaskQueueComponent taskQueue = new TaskQueueComponent();
	private final RequestQueueComponent requestQueue = new RequestQueueComponent();
	private final CompanionBrain brain = new CompanionBrain(this);
	private final CompanionEntityView view = new CompanionEntityView(this);
	private long lastPositionSyncTick = -1L;
	private long lastHurtVoiceTick = -40L;

	public CompanionEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
		super(entityType, level);
		this.setPersistenceRequired();
		this.getNavigation().setCanFloat(true);
		// Prevent vanilla death equipment drops since all 6 equipment slots + 26 bag slots persist in CompanionRecord
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			this.setDropChance(slot, 0.0f);
		}
		// Calm, natural turn rate (32 deg/tick on ground; capped to 8 deg/tick mid-air so jumps never spin)
		this.moveControl = new MoveControl<>(this) {
			@Override
			protected float rotlerp(float current, float target, float maxTurn) {
				float cap = (!this.mob.onGround() && !this.mob.isInWater()) ? 8.0f : 32.0f;
				return super.rotlerp(current, target, Math.min(maxTurn, cap));
			}
		};
		// Vanilla LookControl skips head clamping when getNavigation().isDone() is true (which is always true under A*)
		this.lookControl = new LookControl(this) {
			@Override
			protected void clampHeadRotationToBody() {
				if (brain.locomotion().isActive() || !this.mob.getNavigation().isDone()) {
					if (this.lookAtCooldown <= 0) {
						this.mob.yHeadRot = this.rotateTowards(this.mob.yHeadRot, this.mob.yBodyRot, 18.0f);
					}
					this.mob.yHeadRot = Mth.rotateIfNecessary(
							this.mob.yHeadRot, this.mob.yBodyRot, (float) this.mob.getMaxHeadYRot());
				}
			}
		};
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 20.0)
				.add(Attributes.MOVEMENT_SPEED, 0.28)
				.add(Attributes.FOLLOW_RANGE, 48.0)
				.add(Attributes.ATTACK_DAMAGE, 2.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_EXPRESSION_PACKED, ExpressionState.DEFAULT.pack());
		builder.define(DATA_OWNER_UUID, "");
	}

	@Override
	protected void registerGoals() {
		// Intentionally empty: BehaviorTreeRunner is the sole AI brain.
	}

	public void bindToOwner(UUID ownerUuid, int generationId) {
		this.ownerUuid = ownerUuid;
		this.generationId = generationId;
		this.entityData.set(DATA_OWNER_UUID, ownerUuid != null ? ownerUuid.toString() : "");
	}

	public boolean isOwnedBy(Player player) {
		if (player == null) {
			return false;
		}
		if (ownerUuid != null) {
			return ownerUuid.equals(player.getUUID());
		}
		String synced = this.entityData.get(DATA_OWNER_UUID);
		return synced != null && !synced.isEmpty() && synced.equals(player.getUUID().toString());
	}

	public UUID ownerUuid() { return ownerUuid; }
	public int generationId() { return generationId; }
	public ProfileComponent profile() { return profile; }
	public InventoryComponent inventory() { return inventory; }
	public MindStateComponent mindState() { return mindState; }
	public VitalsComponent vitals() { return vitals; }
	public CompanionStance stance() { return stance; }
	public Optional<BlockPos3i> stayAnchor() { return Optional.ofNullable(stayAnchor); }

	public void applyStance(CompanionStance next, BlockPos3i anchor) {
		this.stance = next != null ? next : CompanionStance.FOLLOW;
		this.stayAnchor = this.stance == CompanionStance.STAY ? anchor : null;
		if (this.stance == CompanionStance.STAY) {
			this.getNavigation().stop();
			this.brain.locomotion().clear();
		}
	}

	public boolean setStanceFromOwner(ServerPlayer requester, CompanionStance next) {
		if (ownerUuid == null || !ownerUuid.equals(requester.getUUID()) || next == null) {
			return false;
		}
		BlockPos3i anchor = next == CompanionStance.STAY
				? new BlockPos3i(getBlockX(), getBlockY(), getBlockZ())
				: null;
		applyStance(next, anchor);
		if (level() instanceof ServerLevel serverLevel) {
			Optional<BlockPos> savedAnchor = anchor != null
					? Optional.of(new BlockPos(anchor.x(), anchor.y(), anchor.z()))
					: Optional.empty();
			WorldCompanionManager.get(serverLevel.getServer()).updateStance(ownerUuid, next, savedAnchor);
		}
		CompanionVoiceService.play(this, VoiceEvent.AGREE);
		view.social().notifyOwnerLocalized("message.soulmate.stance_changed", Component.translatable(next.translationKey()));
		return true;
	}
	public void syncStateToManagerNow() {
		if (level() instanceof ServerLevel serverLevel && ownerUuid != null && !isDeadOrDying()) {
			WorldCompanionManager.get(serverLevel.getServer()).syncRuntimeState(this, serverLevel);
		}
	}

	public TaskQueueComponent taskQueue() { return taskQueue; }
	public RequestQueueComponent requestQueue() { return requestQueue; }
	public CompanionBrain brain() { return brain; }
	public SkillComponent skills() { return brain.memoryStore().get(SkillComponent.TYPE); }
	public CompanionNavigationService navigationService() { return brain.locomotion(); }
	public CompanionView asView() { return view; }

	public ExpressionState expressionState() {
		return ExpressionState.unpack(this.entityData.get(DATA_EXPRESSION_PACKED));
	}

	public void setExpressionState(ExpressionState state) {
		int packed = (state != null ? state : ExpressionState.DEFAULT).pack();
		if (this.entityData.get(DATA_EXPRESSION_PACKED) != packed) {
			this.entityData.set(DATA_EXPRESSION_PACKED, packed);
		}
	}

	public void applyProfile(ProfileComponent updated) {
		this.profile = Objects.requireNonNull(updated, "profile");
		if (updated.configured()) {
			this.setCustomName(Component.literal(updated.name()));
			this.setCustomNameVisible(true);
		}
	}

	public boolean issueOrder(ServerPlayer requester, Identifier taskId, Map<String, String> rawParams) {
		if (ownerUuid == null || !ownerUuid.equals(requester.getUUID())) {
			return false;
		}
		Optional<CompanionTaskDefinition> defOpt = SoulMateRegistriesImpl.instance().tasks().get(taskId);
		if (defOpt.isEmpty()) {
			return false;
		}
		CompanionTaskDefinition def = defOpt.get();
		if (!def.requiredSkills().isEmpty() && !skills().hasAllSkills(def.requiredSkills())) {
			Identifier missing = def.requiredSkills().stream()
					.filter(id -> !skills().hasSkill(id))
					.findFirst()
					.orElse(def.requiredSkills().iterator().next());
			Component skillName = Component.translatableWithFallback(
					"skill." + missing.getNamespace() + "." + missing.getPath() + ".name",
					missing.getPath());
			view.social().notifyOwnerLocalized("message.soulmate.task.skill_required", skillName);
			CompanionVoiceService.play(this, VoiceEvent.DECLINE);
			return false;
		}
		TaskInstance instance = new TaskInstance(
				def.id(), def.normalizeParams(rawParams), requester.getUUID(), level().getGameTime());
		if (!SoulMateEvents.fireBeforeTaskStart(view, instance)) {
			return false;
		}
		taskQueue.replaceActive(instance);
		SoulMateEvents.fireTaskStarted(view, instance);
		CompanionVoiceService.play(this, VoiceEvent.AGREE);
		Component taskLabel = Component.translatableWithFallback(
				"task." + def.id().getNamespace() + "." + def.id().getPath() + ".name",
				def.displayName());
		view.social().notifyOwnerLocalized("message.soulmate.order_started", taskLabel);
		return true;
	}

	public boolean enqueueOrderInternal(Identifier taskId, Map<String, String> rawParams) {
		if (ownerUuid == null) {
			return false;
		}
		Optional<CompanionTaskDefinition> defOpt = SoulMateRegistriesImpl.instance().tasks().get(taskId);
		if (defOpt.isEmpty()) {
			return false;
		}
		CompanionTaskDefinition def = defOpt.get();
		if (!def.requiredSkills().isEmpty() && !skills().hasAllSkills(def.requiredSkills())) {
			Identifier missing = def.requiredSkills().stream()
					.filter(id -> !skills().hasSkill(id))
					.findFirst()
					.orElse(def.requiredSkills().iterator().next());
			Component skillName = Component.translatableWithFallback(
					"skill." + missing.getNamespace() + "." + missing.getPath() + ".name",
					missing.getPath());
			view.social().notifyOwnerLocalized("message.soulmate.task.skill_required", skillName);
			CompanionVoiceService.play(this, VoiceEvent.DECLINE);
			return false;
		}
		TaskInstance instance = new TaskInstance(
				def.id(), def.normalizeParams(rawParams), ownerUuid, level().getGameTime());
		if (!SoulMateEvents.fireBeforeTaskStart(view, instance)) {
			return false;
		}
		boolean queued = taskQueue.enqueue(instance);
		if (queued) {
			SoulMateEvents.fireTaskStarted(view, instance);
		}
		return queued;
	}

	public Optional<RequestResult> submitRequest(
			ServerPlayer requester, Identifier requestId, Map<String, String> rawParams) {
		if (ownerUuid == null || !ownerUuid.equals(requester.getUUID())) {
			return Optional.empty();
		}
		Optional<CompanionRequestHandler> handlerOpt = SoulMateRegistriesImpl.instance().requests().get(requestId);
		if (handlerOpt.isEmpty()) {
			return Optional.empty();
		}
		CompanionRequestHandler handler = handlerOpt.get();
		long gameTime = level().getGameTime();
		RequestInstance instance = new RequestInstance(
				handler.id(), handler.normalizeParams(rawParams), requester.getUUID(), gameTime);
		if (!SoulMateEvents.fireBeforeRequestEvaluate(view, instance)) {
			return Optional.empty();
		}
		RequestResult result = handler.evaluate(new RequestContext(view, instance, gameTime));
		CompanionVoiceService.play(this, result.voiceEvent());
		if (!result.responseMessage().isBlank()) {
			view.social().notifyOwner(result.responseMessage());
		}
		if (result.outcome() == RequestResult.Outcome.ACCEPTED_ASYNC && result.followUpSubtree().isPresent()) {
			requestQueue.setActive(new ActiveRequest(instance, result.followUpSubtree().get()));
		}
		SoulMateEvents.fireRequestHandled(view, instance);
		return Optional.of(result);
	}

	public boolean openInventoryMenu(ServerPlayer requester) {
		if (ownerUuid == null || !ownerUuid.equals(requester.getUUID())) {
			return false;
		}
		if (requester.level() != this.level() || requester.distanceToSqr(this) > 10.0 * 10.0) {
			requester.sendSystemMessage(Component.translatable("message.soulmate.bag.too_far", profile.name()));
			return false;
		}
		requester.openMenu(new SimpleMenuProvider(
				(syncId, playerInv, p) -> new CompanionEquipmentMenu(syncId, playerInv, new CompanionInventoryContainer(this)),
				Component.translatable("screen.soulmate.bag.title", profile.name())));
		return true;
	}

	public boolean unlockSkill(ServerPlayer requester, Identifier skillId) {
		if (ownerUuid == null || !ownerUuid.equals(requester.getUUID()) || skillId == null) {
			return false;
		}
		var nodeOpt = SoulMateRegistriesImpl.instance().skills().get(skillId);
		if (nodeOpt.isEmpty()) {
			return false;
		}
		var node = nodeOpt.get();
		if (!skills().unlock(node)) {
			return false;
		}
		CompanionVoiceService.play(this, VoiceEvent.TASK_DONE);
		Component skillName = Component.translatableWithFallback(node.nameTranslationKey(), node.id().getPath());
		view.social().notifyOwnerLocalized("message.soulmate.skill.unlocked", skillName);
		syncStateToManagerNow();
		return true;
	}

	public boolean cancelOrders(ServerPlayer requester) {
		if (ownerUuid == null || !ownerUuid.equals(requester.getUUID())) {
			return false;
		}
		boolean hadActive = taskQueue.activeTask().isPresent() || requestQueue.activeRequest().isPresent();
		taskQueue.activeTask().ifPresent(t ->
				brain.memoryStore().get(OwnerPreferenceMemory.TYPE).observeCancelledTask(t.taskId().toString()));
		taskQueue.clearAll();
		requestQueue.clear();
		if (level() instanceof ServerLevel serverLevel) {
			WorldCompanionManager.get(serverLevel.getServer()).clearTaskQueue(ownerUuid);
			brain.resetOnCancel(serverLevel);
		} else {
			brain.locomotion().clear();
			brain.gaze().clearAll();
		}
		if (hadActive) {
			view.social().notifyOwnerLocalized("message.soulmate.order_cancelled");
		}
		return hadActive;
	}

	public boolean gotoWaypoint(ServerPlayer requester, WaypointMemory.Waypoint wp) {
		if (ownerUuid == null || !ownerUuid.equals(requester.getUUID()) || wp == null) {
			return false;
		}
		taskQueue.clearAll();
		requestQueue.clear();
		if (level() instanceof ServerLevel serverLevel) {
			WorldCompanionManager.get(serverLevel.getServer()).clearTaskQueue(ownerUuid);
			brain.resetOnCancel(serverLevel);
		} else {
			brain.locomotion().clear();
			brain.gaze().clearAll();
		}
		applyStance(CompanionStance.STAY, wp.pos());
		brain.btRunner().blackboard().set(
				StayNearAnchorImpulse.KEY_PENDING_ANCHOR_ARRIVAL,
				Boolean.TRUE,
				level().getGameTime() + 1200L);
		brain.btRunner().wakeUp();
		syncStateToManagerNow();
		requester.sendSystemMessage(Component.translatable(
				"message.soulmate.waypoint.goto", wp.name(), wp.pos().x(), wp.pos().y(), wp.pos().z()));
		return true;
	}

	public BehaviorTreeRunner btRunner() {
		return brain.btRunner();
	}

	public void setSmoothLookTarget(double x, double y, double z, long holdTicks) {
		brain.gaze().request(GazeController.Priority.INTERACT_AND_TOSS, x, y, z, holdTicks, this.level().getGameTime());
	}

	public void clearLookTarget() {
		brain.gaze().clearAtOrBelow(GazeController.Priority.INTERACT_AND_TOSS);
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || !isOwnedBy(player)) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer serverPlayer) {
			SoulMateNetworking.sendOpenMenu(serverPlayer, this);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (ownerUuid == null) {
			return;
		}
		WorldCompanionManager manager = WorldCompanionManager.get(level.getServer());
		if (!manager.isCurrentGeneration(ownerUuid, getUUID(), generationId)) {
			SoulMateMod.LOGGER.info(
					"Discarding stale companion entity {} (gen {}) for owner {}",
					getUUID(), generationId, ownerUuid);
			discard();
			return;
		}

		long gameTime = level.getGameTime();
		if (lastPositionSyncTick < 0L || gameTime - lastPositionSyncTick >= POSITION_SYNC_INTERVAL_TICKS) {
			lastPositionSyncTick = gameTime;
			manager.syncRuntimeState(this, level);
		}
		if ((gameTime + Math.abs(getId())) % 20L == 0L) {
			ServerPlayer onlineOwner = level.getServer().getPlayerList().getPlayer(ownerUuid);
			if (onlineOwner != null && !onlineOwner.isRemoved()) {
				SoulMateNetworking.sendUiSync(onlineOwner, this, false);
			}
		}

		brain.tick(level);
	}

	@Override
	public int getMaxHeadXRot() {
		return 85;
	}

	@Override
	public int getMaxHeadYRot() {
		return 65;
	}

	@Override
	public EntityDimensions getDefaultDimensions(Pose pose) {
		return pose == Pose.SWIMMING ? SWIMMING_DIMENSIONS : super.getDefaultDimensions(pose);
	}

	@Override
	public boolean isVisuallySwimming() {
		return this.isSwimming() || this.hasPose(Pose.SWIMMING);
	}

	@Override
	public void updateSwimming() {
		// Swimming state is driven by CompanionSwimController on the server (without requiring vanilla sprint).
		// On the client, leave synced FLAG_SWIMMING and DATA_POSE untouched so swimAmount animates smoothly.
		if (!this.level().isClientSide() && (!this.isInWater() || this.isPassenger())) {
			if (this.isSwimming()) {
				this.setSwimming(false);
			}
			if (this.getPose() == Pose.SWIMMING) {
				this.setPose(Pose.STANDING);
			}
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource damageSource, float amount) {
		if (!SoulMateConfig.current().ownerFriendlyFire()
				&& ownerUuid != null
				&& !damageSource.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			Entity attacker = damageSource.getEntity();
			if (attacker == null && damageSource.getDirectEntity() instanceof Projectile projectile) {
				attacker = projectile.getOwner();
			}
			if (attacker != null && ownerUuid.equals(attacker.getUUID())) {
				return false;
			}
		}
		boolean hurt = super.hurtServer(level, damageSource, amount);
		if (hurt && isAlive()) {
			long now = level.getGameTime();
			brain.btRunner().wakeUp();
			mindState.adjustMood(-0.05f);
			brain.memory().record(MemoryEvent.of(MemoryEventType.COMPANION_HURT, damageSource.getMsgId(), now, 6));
			if (amount >= 6.0f || getHealth() <= 6.0f) {
				brain.spatialMemory().rememberDangerZone(
						new BlockPos3i(getBlockX(), getBlockY(), getBlockZ()),
						damageSource.getMsgId(),
						Math.min(2.0f, amount / 5.0f),
						6000L,
						now);
				brain.driftPersonality(0.0f, 0.0f, 0.0f, 0.0f, 0.005f);
			}
			if (now - lastHurtVoiceTick >= 20L) {
				lastHurtVoiceTick = now;
				CompanionVoiceService.play(this, VoiceEvent.HURT);
			}
		}
		return hurt;
	}

	@Override
	public void die(DamageSource damageSource) {
		if (level() instanceof ServerLevel serverLevel && ownerUuid != null) {
			long now = serverLevel.getGameTime();
			brain.spatialMemory().setActiveDimension(serverLevel.dimension().identifier().toString());
			brain.spatialMemory().rememberDangerZone(
					new BlockPos3i(getBlockX(), getBlockY(), getBlockZ()),
					"death:" + damageSource.getMsgId(),
					2.5f,
					12000L,
					now);
			brain.longTermMemory().recordMilestone("first_death", damageSource.getMsgId(), now);
			brain.driftPersonality(0.0f, 0.0f, 0.0f, 0.0f, 0.015f);
			brain.onDeath(serverLevel);
			SoulMateEvents.fireCompanionDied(view);
			WorldCompanionManager.get(serverLevel.getServer()).onCompanionDied(this, serverLevel);
		}
		super.die(damageSource);
	}

	@Override
	public boolean removeWhenFarAway(double distanceToClosestPlayer) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (ownerUuid != null) {
			output.store(KEY_OWNER_UUID, UUIDUtil.STRING_CODEC, ownerUuid);
		}
		output.putInt(KEY_GENERATION_ID, generationId);
		output.store(KEY_PROFILE, ProfileComponent.CODEC, profile);
		output.store(KEY_INVENTORY, InventoryComponent.LIST_CODEC, inventory.toList());
		output.store(KEY_MIND_STATE, MindStateComponent.CODEC, mindState.snapshot());
		output.store(KEY_VITALS, VitalsComponent.CODEC, vitals.snapshot());
		output.store(KEY_STANCE, CompanionStance.CODEC, stance);
		if (stayAnchor != null) {
			output.store(KEY_STAY_ANCHOR, BlockPos.CODEC, new BlockPos(stayAnchor.x(), stayAnchor.y(), stayAnchor.z()));
		}
		output.store(KEY_PERSONALITY, BrainMemoryCodecs.PERSONALITY_CODEC, brain.personality());
		output.store(KEY_SPATIAL_MEMORY, BrainMemoryCodecs.SPATIAL_SNAPSHOT_CODEC,
				BrainMemoryCodecs.SpatialSnapshot.from(brain.spatialMemory()));
		output.store(KEY_LONG_TERM_MEMORY, BrainMemoryCodecs.LONG_TERM_MEMORY_CODEC,
				brain.longTermMemory().snapshot());
		Map<String, String> encodedModules = brain.memoryStore().encodeAll(false);
		if (!encodedModules.isEmpty()) {
			output.store(KEY_MEMORY_MODULES, BrainMemoryCodecs.MODULE_DATA_CODEC, encodedModules);
		}
		output.store(KEY_TASK_QUEUE, TaskQueueComponent.Snapshot.CODEC, taskQueue.snapshot());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.ownerUuid = input.read(KEY_OWNER_UUID, UUIDUtil.STRING_CODEC).orElse(null);
		this.entityData.set(DATA_OWNER_UUID, this.ownerUuid != null ? this.ownerUuid.toString() : "");
		this.generationId = input.getIntOr(KEY_GENERATION_ID, 1);
		input.read(KEY_PROFILE, ProfileComponent.CODEC).ifPresent(this::applyProfile);
		input.read(KEY_INVENTORY, InventoryComponent.LIST_CODEC).ifPresent(inventory::loadFromList);
		input.read(KEY_MIND_STATE, MindStateComponent.CODEC).ifPresent(mindState::apply);
		input.read(KEY_VITALS, VitalsComponent.CODEC).ifPresent(vitals::apply);
		this.stance = input.read(KEY_STANCE, CompanionStance.CODEC).orElse(CompanionStance.FOLLOW);
		this.stayAnchor = input.read(KEY_STAY_ANCHOR, BlockPos.CODEC)
				.map(p -> new BlockPos3i(p.getX(), p.getY(), p.getZ()))
				.orElse(null);
		input.read(KEY_PERSONALITY, BrainMemoryCodecs.PERSONALITY_CODEC).ifPresent(brain::setPersonality);
		input.read(KEY_SPATIAL_MEMORY, BrainMemoryCodecs.SPATIAL_SNAPSHOT_CODEC)
				.ifPresent(snap -> snap.applyTo(brain.spatialMemory()));
		input.read(KEY_LONG_TERM_MEMORY, BrainMemoryCodecs.LONG_TERM_MEMORY_CODEC)
				.ifPresent(snap -> brain.longTermMemory().applySnapshot(snap));
		input.read(KEY_MEMORY_MODULES, BrainMemoryCodecs.MODULE_DATA_CODEC)
				.ifPresent(brain::loadMemoryModules);
		input.read(KEY_TASK_QUEUE, TaskQueueComponent.Snapshot.CODEC)
				.ifPresent(taskQueue::applySnapshot);
	}
}
