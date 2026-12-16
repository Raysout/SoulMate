package com.soulmate.core.anim;

import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.Posture;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-entity client-side damped animation state providing smooth frame-rate-independent
 * transitions between idle, walking, sprinting, crouching, swimming, jumping, landing,
 * turn banking, expression gestures/postures, and Stage 16 synced 4-layer network/preview clips.
 */
public final class CompanionAnimState {
	private static final Map<Integer, CompanionAnimState> BY_ENTITY_ID = new ConcurrentHashMap<>();
	private static final int MAX_CACHED_STATES = 64;

	public record Inputs(
			float ageInTicks,
			float horizontalSpeed,
			float verticalVelocity,
			float bodyYawDeg,
			boolean onGround,
			boolean crouching,
			boolean sprinting,
			float swimAmount,
			float attackTime,
			ExpressionState expression) {
	}

	private boolean initialized = false;
	private float lastAgeInTicks = 0f;
	private float lastBodyYawDeg = 0f;
	private boolean wasOnGround = true;

	// Smoothed blend weights (0..1 or signed)
	private float walkWeight = 0f;
	private float sprintLean = 0f;
	private float crouchWeight = 0f;
	private float swimWeight = 0f;
	private float airborneWeight = 0f;
	private float landingImpact = 0f;
	private float turnBank = 0f;

	// Gesture lifecycle
	private Gesture activeGesture = Gesture.NONE;
	private float gestureElapsedSeconds = 0f;
	private float gestureWeight = 0f;

	// Posture blend
	private Posture currentPosture = Posture.NEUTRAL;
	private float postureWeight = 0f;

	// Stage 16: Synced network / preview clip channel (4-layer v2)
	private Identifier syncedClipId = null;
	private float syncedClipElapsed = 0f;
	private float syncedClipDuration = 0f;
	private float syncedClipTargetWeight = 1.0f;

	public static CompanionAnimState getOrCreate(int entityId) {
		if (BY_ENTITY_ID.size() > MAX_CACHED_STATES && !BY_ENTITY_ID.containsKey(entityId)) {
			BY_ENTITY_ID.clear();
		}
		return BY_ENTITY_ID.computeIfAbsent(entityId, id -> new CompanionAnimState());
	}

	public static void remove(int entityId) {
		BY_ENTITY_ID.remove(entityId);
	}

	public static void clearAll() {
		BY_ENTITY_ID.clear();
	}

	public void playSyncedClip(Identifier clipId, float durationSeconds, float weight) {
		this.syncedClipId = clipId;
		this.syncedClipElapsed = 0f;
		this.syncedClipDuration = Math.max(0.1f, durationSeconds);
		this.syncedClipTargetWeight = clamp01(weight <= 0f ? 1.0f : weight);
	}

	public void setSyncedClipTime(Identifier clipId, float elapsedSeconds, float durationSeconds, float weight) {
		this.syncedClipId = clipId;
		this.syncedClipDuration = Math.max(0.1f, durationSeconds);
		this.syncedClipElapsed = Math.max(0f, Math.min(this.syncedClipDuration, elapsedSeconds));
		this.syncedClipTargetWeight = clamp01(weight <= 0f ? 1.0f : weight);
	}

	public void stopSyncedClip() {
		this.syncedClipId = null;
		this.syncedClipElapsed = 0f;
		this.syncedClipDuration = 0f;
	}

	public Identifier syncedClipId() {
		return syncedClipId;
	}

	public float syncedClipElapsedSeconds() {
		return syncedClipElapsed;
	}

	public float syncedClipEffectiveWeight(AnimationClip clip) {
		if (syncedClipId == null || clip == null || syncedClipDuration <= 0f) {
			return 0f;
		}
		float inW = clip.blendInSeconds() > 0.001f ? clamp01(syncedClipElapsed / clip.blendInSeconds()) : 1.0f;
		float remaining = syncedClipDuration - syncedClipElapsed;
		float outW = clip.blendOutSeconds() > 0.001f ? clamp01(remaining / clip.blendOutSeconds()) : 1.0f;
		return syncedClipTargetWeight * Math.min(inW, outW);
	}

	public void update(Inputs in) {
		if (!initialized) {
			initialized = true;
			lastAgeInTicks = in.ageInTicks();
			lastBodyYawDeg = in.bodyYawDeg();
			wasOnGround = in.onGround();
			currentPosture = in.expression().posture();
			activeGesture = in.expression().gesture();
			return;
		}

		float dtTicks = in.ageInTicks() - lastAgeInTicks;
		if (dtTicks < 0f || dtTicks > 10f) {
			dtTicks = 0.05f;
		}
		lastAgeInTicks = in.ageInTicks();
		float dtSec = dtTicks / 20.0f;
		if (dtSec <= 0.0001f) {
			return;
		}

		// Locomotion targets
		float speedNorm = clamp01(in.horizontalSpeed() / 0.22f);
		float targetSprint = in.sprinting() ? clamp01(in.horizontalSpeed() / 0.25f) : (speedNorm * 0.45f);
		float targetCrouch = in.crouching() ? 1.0f : 0.0f;
		float targetSwim = clamp01(in.swimAmount());
		float targetAir = (!in.onGround() && targetSwim < 0.25f) ? 1.0f : 0.0f;

		walkWeight = damp(walkWeight, speedNorm, 10.0f, dtSec);
		sprintLean = damp(sprintLean, targetSprint, 8.0f, dtSec);
		crouchWeight = damp(crouchWeight, targetCrouch, 12.0f, dtSec);
		swimWeight = damp(swimWeight, targetSwim, 9.0f, dtSec);
		airborneWeight = damp(airborneWeight, targetAir, 12.0f, dtSec);

		// Touchdown landing spring impulse
		if (!wasOnGround && in.onGround() && targetSwim < 0.25f) {
			float impact = clamp01(Math.abs(in.verticalVelocity()) * 1.4f + 0.35f);
			landingImpact = Math.max(landingImpact, impact);
		}
		wasOnGround = in.onGround();
		landingImpact = damp(landingImpact, 0.0f, 11.0f, dtSec);

		// Turn banking from angular yaw velocity
		float yawDelta = wrapDegrees(in.bodyYawDeg() - lastBodyYawDeg);
		lastBodyYawDeg = in.bodyYawDeg();
		float yawVelDegPerSec = yawDelta / dtSec;
		float targetBank = Math.max(-1.0f, Math.min(1.0f, (yawVelDegPerSec / 180.0f) * (0.25f + 0.75f * walkWeight)));
		turnBank = damp(turnBank, targetBank, 9.0f, dtSec);

		// Posture transition
		Posture targetPosture = in.expression().posture();
		if (targetPosture != currentPosture) {
			postureWeight = damp(postureWeight, 0.0f, 10.0f, dtSec);
			if (postureWeight < 0.05f) {
				currentPosture = targetPosture;
			}
		} else {
			float desired = (currentPosture == Posture.NEUTRAL) ? 0.0f : 1.0f;
			postureWeight = damp(postureWeight, desired, 8.0f, dtSec);
		}

		// Gesture lifecycle with smooth fade-in / fade-out
		Gesture targetGesture = in.expression().gesture();
		if (targetGesture != Gesture.NONE) {
			if (targetGesture != activeGesture) {
				activeGesture = targetGesture;
				gestureElapsedSeconds = 0f;
			} else {
				gestureElapsedSeconds += dtSec;
			}
			gestureWeight = damp(gestureWeight, 1.0f, 12.0f, dtSec);
		} else {
			gestureElapsedSeconds += dtSec;
			gestureWeight = damp(gestureWeight, 0.0f, 10.0f, dtSec);
			if (gestureWeight < 0.02f) {
				activeGesture = Gesture.NONE;
				gestureElapsedSeconds = 0f;
			}
		}

		// Stage 16: Advance synced network / preview clip timer
		if (syncedClipId != null) {
			syncedClipElapsed += dtSec;
			if (syncedClipElapsed >= syncedClipDuration) {
				stopSyncedClip();
			}
		}
	}

	public float walkWeight() { return walkWeight; }
	public float sprintLean() { return sprintLean; }
	public float crouchWeight() { return crouchWeight; }
	public float swimWeight() { return swimWeight; }
	public float airborneWeight() { return airborneWeight; }
	public float landingImpact() { return landingImpact; }
	public float turnBank() { return turnBank; }
	public Gesture activeGesture() { return activeGesture; }
	public float gestureElapsedSeconds() { return gestureElapsedSeconds; }
	public float gestureWeight() { return gestureWeight; }
	public Posture currentPosture() { return currentPosture; }
	public float postureWeight() { return postureWeight; }

	private static float damp(float current, float target, float lambda, float dtSec) {
		float alpha = 1.0f - (float) Math.exp(-lambda * dtSec);
		return current + (target - current) * alpha;
	}

	private static float clamp01(float v) {
		if (!Float.isFinite(v)) {
			return 0f;
		}
		return Math.max(0f, Math.min(1f, v));
	}

	private static float wrapDegrees(float deg) {
		float d = deg % 360.0f;
		if (d >= 180.0f) {
			d -= 360.0f;
		}
		if (d < -180.0f) {
			d += 360.0f;
		}
		return d;
	}
}
