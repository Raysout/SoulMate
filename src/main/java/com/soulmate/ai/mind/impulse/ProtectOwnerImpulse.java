package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

/**
 * Autonomous defensive impulse: steps in to protect the owner when a hostile mob threatens them
 * within a strict defensive perimeter ({@code <= 8} blocks around the owner), never chasing mobs far away.
 */
public final class ProtectOwnerImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("protect_owner");
	private static final double PROTECT_RADIUS = 8.0;
	private static final double MAX_ENGAGE_OWNER_DIST_SQ = 18.0 * 18.0;
	private static final double REGROUP_DIST_SQ = 5.0 * 5.0;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.COMBAT;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		if (!situation.ownerPresent() || !situation.hostileNearOwner()) {
			return ImpulseScore.NONE;
		}
		if (situation.ownerDistanceSq() > MAX_ENGAGE_OWNER_DIST_SQ) {
			return ImpulseScore.NONE;
		}
		// Higher urgency if owner is hurt or mob is very close
		double urgency = situation.isOwnerLowHealth() || situation.hostileNearOwnerDistSq() <= 16.0
				? 0.92
				: 0.86;
		return ImpulseScore.of(urgency, 20, 10, "hostile_near_owner");
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new ProtectOwnerNode();
	}

	private static final class ProtectOwnerNode implements BtNode {
		private static final float DISENGAGE_HP_RATIO = 0.40f;
		private static final long DISENGAGE_HEAL_COOLDOWN = 40L;
		private boolean recordedDefense = false;
		private long lastDisengageHealTick = Long.MIN_VALUE;

		@Override
		public BtStatus tick(BtContext ctx) {
			var body = ctx.companion().body();
			var bag = ctx.companion().bag();
			var social = ctx.companion().social();
			if (!social.isOwnerOnline() || !social.isOwnerInSameDimension()) {
				return BtStatus.FAILURE;
			}
			// Tactical disengage & heal: at < 40% HP with food in bag, briefly pull back and eat before re-engaging
			long now = ctx.gameTime();
			if (body.health() < body.maxHealth() * DISENGAGE_HP_RATIO
					&& bag.edibleCount() > 0
					&& (lastDisengageHealTick == Long.MIN_VALUE || now - lastDisengageHealTick >= DISENGAGE_HEAL_COOLDOWN)) {
				ctx.companion().motor().navigateToOwner(1.22);
				if (bag.tryEatFood()) {
					lastDisengageHealTick = now;
					ctx.companion().recordTacticalNote("combat_disengage_heal");
					return BtStatus.RUNNING;
				}
			}
			// Never wander far from the owner while defending
			if (social.distanceToOwnerSq() > MAX_ENGAGE_OWNER_DIST_SQ) {
				ctx.companion().motor().navigateToOwner(1.18);
				return BtStatus.RUNNING;
			}

			boolean engaged = social.assistOwnerAgainstHostiles(PROTECT_RADIUS);
			if (engaged) {
				if (!recordedDefense) {
					recordedDefense = true;
					ctx.companion().mind().adjustTrust(0.25f);
					ctx.companion().mind().recordMemory(MemoryEvent.of(
							MemoryEventType.PROTECTED_OWNER,
							"fended_off_hostile",
							ctx.gameTime(),
							6));
				}
				return BtStatus.RUNNING;
			}

			// If no threat remains in defensive range, regroup near owner or finish cleanly
			if (social.distanceToOwnerSq() > REGROUP_DIST_SQ) {
				ctx.companion().motor().navigateToOwner(1.12);
				return BtStatus.RUNNING;
			}
			ctx.companion().motor().stop();
			return BtStatus.SUCCESS;
		}

		@Override
		public void onStop(BtContext ctx) {
			recordedDefense = false;
			ctx.companion().motor().stop();
		}
	}
}
