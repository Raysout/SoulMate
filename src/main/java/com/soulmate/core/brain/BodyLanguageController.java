package com.soulmate.core.brain;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.Posture;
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
	private final OwnerBehaviorTracker ownerTracker = new OwnerBehaviorTracker();

	private int greetSequenceTicksRemaining = 0;
	private long lastTorchCheckTick = -1L;
	private Posture posture = Posture.NEUTRAL;
	private Gesture gesture = Gesture.NONE;
	private int gestureTicksRemaining = 0;
	private ExpressionMood expressionMood = ExpressionMood.CALM;

	public BodyLanguageController(CompanionEntity companion) {
		this.companion = companion;
	}

	/**
	 * Lightweight 20 Hz tick called from {@link CompanionBrain#tick(ServerLevel)}.
	 */
	public void tick(ServerLevel level, ServerPlayer owner, long gameTime) {
		// 1. Observe fast owner Shift-Shift greetings and temporal owner behavior at full 20 Hz
		boolean ownerPresent = owner != null && owner.level() == level && owner.isAlive();
		ownerTracker.tick(owner, ownerPresent, gameTime);
		boolean ownerNear = ownerPresent && companion.distanceToSqr(owner) <= GREET_DETECT_DIST_SQ;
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

		// 3. Decay timed upper-body semantic gestures back to NONE and sync 3-channel ExpressionState to clients
		if (gestureTicksRemaining > 0) {
			gestureTicksRemaining--;
			if (gestureTicksRemaining == 0) {
				gesture = Gesture.NONE;
			}
		}
		companion.setExpressionState(expressionState());

		// 4. Calm contextual torch holding in dark areas & DangerZone alertness when idle (never interrupts active orders/requests/combat)
		if (lastTorchCheckTick < 0L || gameTime - lastTorchCheckTick >= TORCH_CHECK_INTERVAL_TICKS) {
			lastTorchCheckTick = gameTime;
			boolean busy = companion.taskQueue().activeTask().isPresent()
					|| companion.requestQueue().activeRequest().isPresent()
					|| companion.brain().situation().hostileNearOwner();
			if (!busy) {
				BlockPos3i myPos = new BlockPos3i(companion.getBlockX(), companion.getBlockY(), companion.getBlockZ());
				boolean nearDanger = companion.brain().spatialMemory()
						.nearestDangerZone(myPos, 8.0, gameTime).isPresent();
				if (nearDanger) {
					setPosture(Posture.ALERT);
					setExpressionMood(ExpressionMood.WORRIED);
				} else if (posture == Posture.ALERT && expressionMood == ExpressionMood.WORRIED) {
					setPosture(Posture.NEUTRAL);
					setExpressionMood(ExpressionMood.CALM);
				}
				if (companion.brain().situation().isDark()) {
					companion.inventory().equipTorchIfPresent(companion);
				}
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
				playGesture(Gesture.WAVE, 16);
				spawnParticles(level, ParticleTypes.HEART, 3, 0.35);
			}
			case WAVE -> playGesture(Gesture.WAVE, 12);
			case HAPPY_HEART -> {
				setExpressionMood(ExpressionMood.HAPPY);
				spawnParticles(level, ParticleTypes.HEART, 4, 0.40);
			}
			case ALERT -> {
				setExpressionMood(ExpressionMood.WORRIED);
				spawnParticles(level, ParticleTypes.CRIT, 3, 0.25);
			}
			case RELIEF -> {
				setExpressionMood(ExpressionMood.CALM);
				spawnParticles(level, ParticleTypes.HAPPY_VILLAGER, 3, 0.35);
			}
		}
	}

	public void setPosture(Posture next) {
		Posture resolved = next != null ? next : Posture.NEUTRAL;
		if (this.posture == resolved) {
			return;
		}
		boolean wasCuriousCrouch = this.posture == Posture.CURIOUS_CROUCH;
		this.posture = resolved;
		if (greetSequenceTicksRemaining == 0) {
			if (resolved == Posture.CURIOUS_CROUCH) {
				applyCrouchPose(true);
			} else if (wasCuriousCrouch) {
				applyCrouchPose(false);
			}
		}
		companion.setExpressionState(expressionState());
	}

	public void playGesture(Gesture next, int durationTicks) {
		Gesture resolved = next != null ? next : Gesture.NONE;
		this.gesture = resolved;
		this.gestureTicksRemaining = resolved == Gesture.NONE ? 0 : Math.max(1, durationTicks);
		if (resolved == Gesture.WAVE || resolved == Gesture.POKE_AFK || resolved == Gesture.CELEBRATE) {
			companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
		}
		companion.setExpressionState(expressionState());
	}

	public void setExpressionMood(ExpressionMood next) {
		this.expressionMood = next != null ? next : ExpressionMood.CALM;
		companion.setExpressionState(expressionState());
	}

	public ExpressionState expressionState() {
		return new ExpressionState(posture, gesture, expressionMood);
	}

	public OwnerBehaviorTracker ownerTracker() {
		return ownerTracker;
	}

	public boolean hasPendingOwnerCrouchGreeting(long gameTime) {
		return ownerCrouchDetector.hasPendingGreeting(gameTime);
	}

	public void consumeOwnerCrouchGreeting() {
		ownerCrouchDetector.consume();
	}

	public void clear() {
		if (greetSequenceTicksRemaining > 0 || posture == Posture.CURIOUS_CROUCH) {
			greetSequenceTicksRemaining = 0;
			applyCrouchPose(false);
		}
		posture = Posture.NEUTRAL;
		gesture = Gesture.NONE;
		gestureTicksRemaining = 0;
		expressionMood = ExpressionMood.CALM;
		companion.setExpressionState(ExpressionState.DEFAULT);
		ownerCrouchDetector.reset();
		ownerTracker.reset();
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
