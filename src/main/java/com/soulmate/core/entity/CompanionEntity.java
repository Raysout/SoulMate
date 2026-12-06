package com.soulmate.core.entity;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.RootCompanionTreeFactory;
import com.soulmate.ai.bt.engine.BehaviorTreeRunner;
import com.soulmate.api.CompanionView;
import com.soulmate.api.event.SoulMateEvents;
import com.soulmate.core.state.WorldCompanionManager;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.UUID;

/**
 * Thin Entity shell for the SoulMate companion.
 * Delegates all decision-making to {@link BehaviorTreeRunner} and persistence lifecycle to {@link WorldCompanionManager}.
 */
public final class CompanionEntity extends PathfinderMob {
	private static final String KEY_OWNER_UUID = "OwnerUuid";
	private static final String KEY_GENERATION_ID = "GenerationId";
	private static final int POSITION_SYNC_INTERVAL_TICKS = 40;

	private UUID ownerUuid;
	private int generationId = 1;
	private BehaviorTreeRunner btRunner;
	private final CompanionEntityView view = new CompanionEntityView(this);
	private long lastPositionSyncTick = -1L;

	public CompanionEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
		super(entityType, level);
		this.setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 20.0)
				.add(Attributes.MOVEMENT_SPEED, 0.30)
				.add(Attributes.FOLLOW_RANGE, 32.0)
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

	public UUID ownerUuid() {
		return ownerUuid;
	}

	public int generationId() {
		return generationId;
	}

	public CompanionView asView() {
		return view;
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

		btRunner().tick(view, gameTime);
	}

	@Override
	public void die(DamageSource damageSource) {
		if (level() instanceof ServerLevel serverLevel && ownerUuid != null) {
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
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.ownerUuid = input.read(KEY_OWNER_UUID, UUIDUtil.STRING_CODEC).orElse(null);
		this.generationId = input.getIntOr(KEY_GENERATION_ID, 1);
	}
}
