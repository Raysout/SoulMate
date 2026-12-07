package com.soulmate.core.brain;

import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * 20 Hz expression and body-language layer for the companion:
 * executes animated {@link CompanionEmote} gestures (such as double-crouch greetings and emotion particles),
 * observes fast owner crouch-greetings without missing short presses, and handles calm contextual torch holding.
 */
public final class BodyLanguageController {
	private static final double GREET_DETECT_DIST_SQ = 7.0 * 7.0;
	private static final int TORCH_CHECK_INTERVAL_TICKS = 20;

	private final CompanionEntity companion;
	private final CrouchGreetingDetector ownerCrouchDetector = new CrouchGreetingDetector();

	private int greetSequenceTicksRemaining = 0;
	private long lastTorchCheckTick = -1L;

	public BodyLanguageController(CompanionEntity companion) {
		this.companion = companion;
	}

	/**
	 * Lightweight 20 Hz tick called from {@link CompanionBrain#tick(ServerLevel)}.
	 */
	public void tick(ServerLevel level, ServerPlayer owner, long gameTime) {
		// 1. Observe fast owner Shift-Shift greetings at full 20 Hz so short taps are never missed
		boolean ownerNear = owner != null && owner.level() == level && owner.isAlive()
				&& companion.distanceToSqr(owner) <= GREET_DETECT_DIST_SQ;
		boolean ownerCrouching = ownerNear && (owner.isShiftKeyDown() || owner.isCrouching());
		ownerCrouchDetector.sample(ownerNear, ownerCrouching, gameTime);

		// 2. Drive active multi-tick double-crouch greeting gesture cleanly without fighting swimming
		if (greetSequenceTicksRemaining > 0) {
			greetSequenceTicksRemaining--;
			boolean shouldCrouch = (greetSequenceTicksRemaining >= 11 && greetSequenceTicksRemaining <= 15)
					|| (greetSequenceTicksRemaining >= 2 && greetSequenceTicksRemaining <= 6);
			applyCrouchPose(shouldCrouch);
			if (greetSequenceTicksRemaining == 10) {
				companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			}
		}

		// 3. Calm contextual torch holding in dark areas when idle (never interrupts active orders/requests/combat)
		if (lastTorchCheckTick < 0L || gameTime - lastTorchCheckTick >= TORCH_CHECK_INTERVAL_TICKS) {
			lastTorchCheckTick = gameTime;
			boolean busy = companion.taskQueue().activeTask().isPresent()
					|| companion.requestQueue().activeRequest().isPresent()
					|| companion.brain().situation().hostileNearOwner();
			if (!busy && companion.brain().situation().isDark()) {
				companion.inventory().equipTorchIfPresent(companion);
			}
		}
	}

	public void triggerEmote(CompanionEmote emote, ServerLevel level) {
		if (emote == null) {
			return;
		}
		switch (emote) {
			case GREET_CROUCH -> {
				greetSequenceTicksRemaining = 16;
				spawnParticles(level, ParticleTypes.HEART, 3, 0.35);
			}
			case WAVE -> companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
			case HAPPY_HEART -> spawnParticles(level, ParticleTypes.HEART, 4, 0.40);
			case ALERT -> spawnParticles(level, ParticleTypes.CRIT, 3, 0.25);
			case RELIEF -> spawnParticles(level, ParticleTypes.HAPPY_VILLAGER, 3, 0.35);
		}
	}

	public boolean hasPendingOwnerCrouchGreeting(long gameTime) {
		return ownerCrouchDetector.hasPendingGreeting(gameTime);
	}

	public void consumeOwnerCrouchGreeting() {
		ownerCrouchDetector.consume();
	}

	public void clear() {
		if (greetSequenceTicksRemaining > 0) {
			greetSequenceTicksRemaining = 0;
			applyCrouchPose(false);
		}
		ownerCrouchDetector.reset();
	}

	private void applyCrouchPose(boolean crouching) {
		companion.setShiftKeyDown(crouching);
		if (!companion.isInWater() && companion.getPose() != Pose.SWIMMING) {
			companion.setPose(crouching ? Pose.CROUCHING : Pose.STANDING);
		}
	}

	private void spawnParticles(ServerLevel level, net.minecraft.core.particles.SimpleParticleType type, int count, double spread) {
		level.sendParticles(
				type,
				companion.getX(),
				companion.getEyeY() + 0.35,
				companion.getZ(),
				count,
				spread,
				0.20,
				spread,
				0.02);
	}

	/**
	 * Pure-Java 20 Hz detector for classic Minecraft double-crouch (Shift-Shift) friendly greetings.
	 */
	public static final class CrouchGreetingDetector {
		public static final long DOUBLE_TAP_WINDOW_TICKS = 40L;
		public static final long GREETING_HOLD_TICKS = 35L;

		private boolean wasCrouching = false;
		private long firstPressTick = Long.MIN_VALUE;
		private long pendingUntilTick = Long.MIN_VALUE;

		public void sample(boolean ownerNear, boolean crouching, long gameTime) {
			if (!ownerNear) {
				wasCrouching = false;
				firstPressTick = Long.MIN_VALUE;
				return;
			}
			if (crouching && !wasCrouching) {
				if (firstPressTick != Long.MIN_VALUE && gameTime - firstPressTick <= DOUBLE_TAP_WINDOW_TICKS) {
					pendingUntilTick = gameTime + GREETING_HOLD_TICKS;
					firstPressTick = Long.MIN_VALUE;
				} else {
					firstPressTick = gameTime;
				}
			}
			wasCrouching = crouching;
		}

		public boolean hasPendingGreeting(long gameTime) {
			return pendingUntilTick != Long.MIN_VALUE && gameTime <= pendingUntilTick;
		}

		public void consume() {
			pendingUntilTick = Long.MIN_VALUE;
			firstPressTick = Long.MIN_VALUE;
		}

		public void reset() {
			wasCrouching = false;
			firstPressTick = Long.MIN_VALUE;
			pendingUntilTick = Long.MIN_VALUE;
		}
	}
}
