package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.emotion.EmotionPersonalityMemory;
import com.soulmate.ai.mind.home.HomeAttachmentMemory;
import com.soulmate.ai.mind.progression.BranchProgressionMemory;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.api.mind.progression.ObservationEvent;
import com.soulmate.api.pathing.PathStepStatus;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Brain v3 Home Comfort routine impulse: when the companion has a confirmed Home and experiences
 * storm/rain, night time, or emotional burnout (depression/sadness/anxiety), walks home to rest,
 * warm up, and gently recover emotional well-being.
 */
public final class HomeComfortImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("home_comfort");
	private static final double MAX_HOME_RETURN_DIST_SQ = 48.0 * 48.0;
	private static final long REST_DURATION_TICKS = 100L;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.COMFORT;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		if (!SoulMateConfig.current().progressionAndCoop().homeComfortRoutinesEnabled()) {
			return ImpulseScore.NONE;
		}
		var view = ctx.companion();
		if (situation.hostileNearOwner() || view.mind().stance() == CompanionStance.STAY) {
			return ImpulseScore.NONE;
		}
		Optional<BlockPos3i> homeOpt = view.mind().memories()
				.peek(HomeAttachmentMemory.TYPE)
				.flatMap(HomeAttachmentMemory::activeHome);
		if (homeOpt.isEmpty()) {
			return ImpulseScore.NONE;
		}
		BlockPos3i home = homeOpt.get();
		double dx = (home.x() + 0.5) - view.body().x();
		double dy = (home.y() + 0.5) - view.body().y();
		double dz = (home.z() + 0.5) - view.body().z();
		double distSq = dx * dx + dy * dy + dz * dz;
		if (distSq > MAX_HOME_RETURN_DIST_SQ) {
			return ImpulseScore.NONE;
		}

		boolean burnedOut = false;
		var emoOpt = view.mind().memories().peek(EmotionPersonalityMemory.TYPE);
		if (emoOpt.isPresent()) {
			EmotionPersonalityMemory emo = emoOpt.get();
			burnedOut = emo.get(EmotionType.DEPRESSION) >= 0.45f
					|| emo.get(EmotionType.SADNESS) >= 0.55f
					|| emo.get(EmotionType.ANXIETY) >= 0.55f;
		}
		boolean weatherOrNight = situation.raining() || situation.nightTime();
		if (!burnedOut && !weatherOrNight) {
			return ImpulseScore.NONE;
		}
		// In FOLLOW stance only retreat home if already close (<= 18 blocks) or genuinely burned out
		if (view.mind().stance() == CompanionStance.FOLLOW && !burnedOut && distSq > 18.0 * 18.0) {
			return ImpulseScore.NONE;
		}

		double base = burnedOut ? 0.64 : 0.50;
		return ImpulseScore.of(base, 60, 240, burnedOut ? "home_comfort_recovery" : "home_comfort_shelter");
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new HomeComfortNode();
	}

	private static final class HomeComfortNode implements BtNode {
		private BlockPos3i homePos;
		private long arrivedTick = Long.MIN_VALUE;
		private long startedTick = Long.MIN_VALUE;

		@Override
		public BtStatus tick(BtContext ctx) {
			var view = ctx.companion();
			long now = ctx.gameTime();
			if (homePos == null) {
				homePos = view.mind().memories()
						.peek(HomeAttachmentMemory.TYPE)
						.flatMap(HomeAttachmentMemory::activeHome)
						.orElse(null);
				startedTick = now;
				if (homePos == null) {
					return BtStatus.FAILURE;
				}
			}
			if (now - startedTick > 260L) {
				view.motor().stop();
				return BtStatus.SUCCESS;
			}

			double dx = (homePos.x() + 0.5) - view.body().x();
			double dy = (homePos.y() + 0.5) - view.body().y();
			double dz = (homePos.z() + 0.5) - view.body().z();
			if (dx * dx + dy * dy + dz * dz > 3.5 * 3.5) {
				PathStepStatus step = view.motor().stepToBlock(
						homePos.x(), homePos.y(), homePos.z(),
						2.8, 1.05, false, false, false);
				if (step == PathStepStatus.UNREACHABLE) {
					view.motor().stop();
					return BtStatus.FAILURE;
				}
				return BtStatus.RUNNING;
			}

			view.motor().stop();
			if (arrivedTick == Long.MIN_VALUE) {
				arrivedTick = now;
			}
			if (now - arrivedTick >= REST_DURATION_TICKS) {
				// Gentle emotional recovery + homemaker practice XP
				view.mind().memories().peek(EmotionPersonalityMemory.TYPE).ifPresent(emo -> {
					emo.applyDelta(EmotionType.DEPRESSION, -0.14f, "home_comfort_rest");
					emo.applyDelta(EmotionType.SADNESS, -0.12f, "home_comfort_rest");
					emo.applyDelta(EmotionType.ANXIETY, -0.15f, "home_comfort_rest");
					emo.applyDelta(EmotionType.JOY, 0.08f, "home_comfort_rest");
					emo.applyDelta(EmotionType.AFFECTION, 0.05f, "home_comfort_rest");
				});
				view.mind().memories().get(BranchProgressionMemory.TYPE).recordObservation(
						new ObservationEvent(LifeBranchDefinition.HOMEMAKER, "home_rest", 6.0f, homePos, now, true));
				return BtStatus.SUCCESS;
			}
			return BtStatus.RUNNING;
		}
	}
}
