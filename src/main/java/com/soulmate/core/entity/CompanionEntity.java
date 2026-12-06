package com.soulmate.core.entity;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.RootCompanionTreeFactory;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.api.CompanionView;
import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.api.request.ActiveRequest;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.request.RequestContext;
import com.soulmate.api.request.RequestInstance;
import com.soulmate.api.request.RequestResult;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.core.audio.CompanionVoiceService;
import com.soulmate.core.component.CompanionInventoryContainer;
import com.soulmate.core.component.InventoryComponent;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.component.RequestQueueComponent;
import com.soulmate.core.component.TaskQueueComponent;
import com.soulmate.core.pathing.CompanionNavigationService;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.core.util.CompanionWorldOps;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.player.Player;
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
	private static final int POSITION_SYNC_INTERVAL_TICKS = 40;
	private static final int PASSIVE_PICKUP_INTERVAL_TICKS = 4;

	private UUID ownerUuid;
	private int generationId = 1;
	private ProfileComponent profile = ProfileComponent.DEFAULT_UNCONFIGURED;
	private final InventoryComponent inventory = new InventoryComponent();
	private final TaskQueueComponent taskQueue = new TaskQueueComponent();
	private final RequestQueueComponent requestQueue = new RequestQueueComponent();
	private final CompanionNavigationService navigationService = new CompanionNavigationService(this);
	private BehaviorTreeRunner btRunner;
	private final CompanionEntityView view = new CompanionEntityView(this);
	private long lastPositionSyncTick = -1L;
	private long lastPassivePickupTick = -1L;
	private long lastHurtVoiceTick = -40L;
	private boolean hasLookTarget = false;
	private double lookTargetX;
	private double lookTargetY;
	private double lookTargetZ;
	private long lookUntilGameTime = Long.MIN_VALUE;

	public CompanionEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
		super(entityType, level);
		this.setPersistenceRequired();
		this.getNavigation().setCanFloat(true);
		// Smooth turn rate (45 deg/tick): prevents both vanilla 90-deg snaps and wide-arc waypoint orbiting
		this.moveControl = new MoveControl<>(this) {
			@Override
			protected float rotlerp(float current, float target, float maxTurn) {
				return super.rotlerp(current, target, Math.min(maxTurn, 45.0f));
			}
		};
		// Vanilla LookControl skips head clamping when getNavigation().isDone() is true (which is always true under A*)
		this.lookControl = new LookControl(this) {
			@Override
			protected void clampHeadRotationToBody() {
				if (navigationService.isActive() || !this.mob.getNavigation().isDone()) {
					if (this.lookAtCooldown <= 0) {
						this.mob.yHeadRot = this.rotateTowards(this.mob.yHeadRot, this.mob.yBodyRot, 35.0f);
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
				.add(Attributes.MOVEMENT_SPEED, 0.30)
				.add(Attributes.FOLLOW_RANGE, 48.0)
				.add(Attributes.ATTACK_DAMAGE, 2.0);
	}

	@Override
	protected void registerGoals() {
		// Intentionally empty: BehaviorTreeRunner is the sole AI brain.
	}

	public void bindToOwner(UUID ownerUuid, int generationId) {
		this.ownerUuid = ownerUuid;
		this.generationId = generationId;
	}

	public UUID ownerUuid() { return ownerUuid; }
	public int generationId() { return generationId; }
	public ProfileComponent profile() { return profile; }
	public InventoryComponent inventory() { return inventory; }
	public TaskQueueComponent taskQueue() { return taskQueue; }
	public RequestQueueComponent requestQueue() { return requestQueue; }
	public CompanionNavigationService navigationService() { return navigationService; }
	public CompanionView asView() { return view; }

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
		TaskInstance instance = new TaskInstance(
				def.id(), def.normalizeParams(rawParams), requester.getUUID(), level().getGameTime());
		taskQueue.replaceActive(instance);
		SoulMateEvents.fireTaskStarted(view, instance);
		CompanionVoiceService.play(this, VoiceEvent.AGREE);
		view.notifyOwner("On it! Starting: " + def.displayName());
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
		TaskInstance instance = new TaskInstance(
				def.id(), def.normalizeParams(rawParams), ownerUuid, level().getGameTime());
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
		RequestResult result = handler.evaluate(new RequestContext(view, instance, gameTime));
		CompanionVoiceService.play(this, result.voiceEvent());
		if (!result.responseMessage().isBlank()) {
			view.notifyOwner(result.responseMessage());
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
		requester.openMenu(new SimpleMenuProvider(
				(syncId, playerInv, p) -> ChestMenu.threeRows(syncId, playerInv, new CompanionInventoryContainer(this)),
				Component.literal(profile.name() + " — Bag (1=Hand)")));
		return true;
	}

	public boolean cancelOrders(ServerPlayer requester) {
		if (ownerUuid == null || !ownerUuid.equals(requester.getUUID())) {
			return false;
		}
		boolean hadActive = taskQueue.activeTask().isPresent() || requestQueue.activeRequest().isPresent();
		taskQueue.clearAll();
		requestQueue.clear();
		navigationService.clear();
		if (btRunner != null && level() instanceof ServerLevel serverLevel) {
			btRunner.stopAll(view, serverLevel.getGameTime());
		}
		if (hadActive) {
			view.notifyOwner("Order cancelled.");
		}
		return hadActive;
	}

	public BehaviorTreeRunner btRunner() {
		if (btRunner == null) {
			SoulMateRegistriesImpl registries = SoulMateRegistriesImpl.instance();
			btRunner = new BehaviorTreeRunner(
					RootCompanionTreeFactory.create(registries.behaviorBranches()),
					registries.sensors().all());
		}
		return btRunner;
	}

	public void setSmoothLookTarget(double x, double y, double z, long holdTicks) {
		this.lookTargetX = x;
		this.lookTargetY = y;
		this.lookTargetZ = z;
		this.hasLookTarget = true;
		this.lookUntilGameTime = this.level().getGameTime() + Math.max(1L, holdTicks);
	}

	public void clearLookTarget() {
		this.hasLookTarget = false;
		this.lookUntilGameTime = Long.MIN_VALUE;
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer serverPlayer && ownerUuid != null && ownerUuid.equals(serverPlayer.getUUID())) {
			SoulMateNetworking.sendOpenMenu(serverPlayer, this);
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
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
			manager.updateLastKnownPosition(ownerUuid, GlobalPos.of(level.dimension(), blockPosition()));
		}
		if (lastPassivePickupTick < 0L || gameTime - lastPassivePickupTick >= PASSIVE_PICKUP_INTERVAL_TICKS) {
			lastPassivePickupTick = gameTime;
			CompanionWorldOps.pickupNearbyItems(this, level, 1.5, true);
		}

		btRunner().tick(view, gameTime);
		navigationService.tickSteering(level);

		if (hasLookTarget) {
			if (gameTime > lookUntilGameTime || getNavigation().isInProgress() || navigationService.isActive()) {
				clearLookTarget();
			} else {
				getLookControl().setLookAt(lookTargetX, lookTargetY, lookTargetZ, 24.0f, 85.0f);
				// Smoothly face shoulders toward look target while idle so companion never stands with back turned
				float bodyDiff = Mth.wrapDegrees(this.yHeadRot - this.yBodyRot);
				this.yBodyRot += Mth.clamp(bodyDiff, -14.0f, 14.0f);
			}
		}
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
	public boolean hurtServer(ServerLevel level, DamageSource damageSource, float amount) {
		boolean hurt = super.hurtServer(level, damageSource, amount);
		if (hurt && isAlive()) {
			long now = level.getGameTime();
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
			navigationService.clear();
			if (btRunner != null) {
				btRunner.stopAll(view, serverLevel.getGameTime());
			}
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
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.ownerUuid = input.read(KEY_OWNER_UUID, UUIDUtil.STRING_CODEC).orElse(null);
		this.generationId = input.getIntOr(KEY_GENERATION_ID, 1);
		input.read(KEY_PROFILE, ProfileComponent.CODEC).ifPresent(this::applyProfile);
		input.read(KEY_INVENTORY, InventoryComponent.LIST_CODEC).ifPresent(inventory::loadFromList);
	}
}
