package com.soulmate.core.anim;

import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.Posture;

/**
 * Pure-Java clean-room procedural &amp; keyframe animation evaluator.
 * Guarantees synchronized upper-body vertical motion ({@code HEAD + BODY + RIGHT_ARM + LEFT_ARM})
 * and suppresses extra crouch dips when vanilla crouch is already active so armor, sleeves,
 * and female chest layers never detach or clip into the ground.
 */
public final class ProceduralAnimationEngine {
	private ProceduralAnimationEngine() {
	}

	public static void evaluate(CompanionAnimState anim, CompanionAnimState.Inputs inputs, PoseBuffer out) {
		out.reset();
		float timeSec = inputs.ageInTicks() / 20.0f;
		float swimSuppress = 1.0f - anim.swimWeight();
		// Vanilla HumanoidModel already lowers head/body/arms when crouching; avoid double-dipping into the ground
		float crouchDipGuard = 1.0f - anim.crouchWeight();

		applyBreathingAndMood(timeSec, inputs.expression().mood(), anim.walkWeight(), swimSuppress, out);
		applyLocomotionPlasticity(anim, inputs, swimSuppress, crouchDipGuard, out);

		if (anim.postureWeight() > 0.005f && swimSuppress > 0.1f) {
			applyPosture(anim.currentPosture(), anim.postureWeight() * swimSuppress, crouchDipGuard, timeSec, out);
		}

		if (anim.activeGesture() != Gesture.NONE && anim.gestureWeight() > 0.005f) {
			float gestureWeight = anim.gestureWeight();
			if (anim.activeGesture() == Gesture.DOUBLE_CROUCH) {
				gestureWeight *= crouchDipGuard;
			}
			final float finalWeight = gestureWeight;
			if (finalWeight > 0.005f) {
				CompanionAnimationClipRegistry.get(CompanionAnimationClipRegistry.gestureClipId(anim.activeGesture()))
						.ifPresent(clip -> clip.sample(anim.gestureElapsedSeconds(), finalWeight, out));
			}
		}

		// Stage 16: 4-layer synced network / preview clip channel
		if (anim.syncedClipId() != null) {
			CompanionAnimationClipRegistry.get(anim.syncedClipId()).ifPresent(clip -> {
				float w = anim.syncedClipEffectiveWeight(clip);
				if (w > 0.005f) {
					clip.sample(anim.syncedClipElapsedSeconds(), w, out);
				}
			});
		}

		out.clampSafeBounds();
	}

	/**
	 * Applies a uniform vertical pixel offset to the entire upper body (head, torso, both arms)
	 * so shoulders, sleeves, armor, and chest layers stay locked together.
	 */
	private static void addUpperBodyY(PoseBuffer out, float dy) {
		if (Math.abs(dy) < 0.0001f) {
			return;
		}
		out.add(AnimationBone.HEAD, 0f, 0f, 0f, 0f, dy, 0f);
		out.add(AnimationBone.BODY, 0f, 0f, 0f, 0f, dy, 0f);
		out.add(AnimationBone.RIGHT_ARM, 0f, 0f, 0f, 0f, dy, 0f);
		out.add(AnimationBone.LEFT_ARM, 0f, 0f, 0f, 0f, dy, 0f);
	}

	private static void applyBreathingAndMood(
			float timeSec,
			ExpressionMood mood,
			float walkWeight,
			float swimSuppress,
			PoseBuffer out) {
		float freq = switch (mood) {
			case WORRIED -> 3.2f;
			case HAPPY -> 2.5f;
			case SLEEPY -> 1.3f;
			case HUNGRY -> 1.7f;
			case FOCUSED -> 2.0f;
			case CALM -> 1.9f;
		};
		float amp = (1.0f - walkWeight * 0.6f) * swimSuppress;
		float breath = (float) Math.sin(timeSec * freq);
		float breathCos = (float) Math.cos(timeSec * freq);

		// Gentle synchronized chest rise (zero helmet/chestplate jitter)
		addUpperBodyY(out, -breath * 0.06f * amp);
		out.add(AnimationBone.BODY, breath * 0.012f * amp, 0f, 0f);
		out.add(AnimationBone.HEAD, -breath * 0.010f * amp, 0f, breathCos * 0.010f * amp);
		out.add(AnimationBone.RIGHT_ARM, breath * 0.022f * amp, 0f, (0.03f + breath * 0.020f) * amp);
		out.add(AnimationBone.LEFT_ARM, -breath * 0.022f * amp, 0f, -(0.03f + breath * 0.020f) * amp);

		switch (mood) {
			case HAPPY -> out.add(AnimationBone.HEAD, -0.03f * amp, 0f, (float) Math.sin(timeSec * 2.0f) * 0.035f * amp);
			case WORRIED -> {
				out.add(AnimationBone.RIGHT_ARM, -0.08f * amp, 0f, 0.03f * amp);
				out.add(AnimationBone.LEFT_ARM, -0.08f * amp, 0f, -0.03f * amp);
			}
			case SLEEPY -> {
				out.add(AnimationBone.HEAD, 0.10f * amp, 0f, 0.05f * amp);
				out.add(AnimationBone.BODY, 0.04f * amp, 0f, 0f);
			}
			case HUNGRY -> out.add(AnimationBone.BODY, 0.05f * amp, 0f, 0f);
			case FOCUSED -> out.add(AnimationBone.BODY, 0.03f * amp, 0f, 0f);
			case CALM -> {
			}
		}
	}

	private static void applyLocomotionPlasticity(
			CompanionAnimState anim,
			CompanionAnimState.Inputs inputs,
			float swimSuppress,
			float crouchDipGuard,
			PoseBuffer out) {
		// Acceleration forward lean (proportional to smoothed sprint/walk speed)
		float forwardLean = anim.sprintLean() * 0.14f * swimSuppress * crouchDipGuard;
		if (forwardLean > 0.001f) {
			out.add(AnimationBone.BODY, forwardLean, 0f, 0f);
			out.add(AnimationBone.HEAD, -forwardLean * 0.55f, 0f, 0f);
		}

		// Turn banking (torso rolls gently into turn; head counter-rolls for Look-Before-Act stability)
		float bank = anim.turnBank() * 0.12f * swimSuppress;
		if (Math.abs(bank) > 0.001f) {
			out.add(AnimationBone.BODY, 0f, 0f, bank);
			out.add(AnimationBone.HEAD, 0f, 0f, -bank * 0.5f);
			out.add(AnimationBone.RIGHT_ARM, 0f, 0f, bank * 0.30f);
			out.add(AnimationBone.LEFT_ARM, 0f, 0f, bank * 0.30f);
		}

		// Jump lift (airborne poise)
		float air = anim.airborneWeight() * swimSuppress;
		if (air > 0.01f) {
			float vyClamp = Math.max(-0.5f, Math.min(0.5f, inputs.verticalVelocity()));
			out.add(AnimationBone.RIGHT_ARM, (-0.22f - vyClamp * 0.35f) * air, 0f, 0.14f * air);
			out.add(AnimationBone.LEFT_ARM, (-0.22f - vyClamp * 0.35f) * air, 0f, -0.14f * air);
			out.add(AnimationBone.RIGHT_LEG, 0.14f * air, 0f, 0f);
			out.add(AnimationBone.LEFT_LEG, -0.10f * air, 0f, 0f);
		}

		// Soft landing spring compression (uniform upper-body dip, suppressed if already crouching)
		float land = anim.landingImpact() * swimSuppress * crouchDipGuard;
		if (land > 0.01f) {
			addUpperBodyY(out, 0.65f * land);
			out.add(AnimationBone.BODY, 0.11f * land, 0f, 0f);
			out.add(AnimationBone.HEAD, -0.06f * land, 0f, 0f);
			out.add(AnimationBone.RIGHT_ARM, 0.10f * land, 0f, 0.10f * land);
			out.add(AnimationBone.LEFT_ARM, 0.10f * land, 0f, -0.10f * land);
			out.add(AnimationBone.RIGHT_LEG, -0.14f * land, 0f, 0f);
			out.add(AnimationBone.LEFT_LEG, 0.14f * land, 0f, 0f);
		}

		// Expressive attack / mining / chopping swing (torso follow-through)
		float swing = inputs.attackTime();
		if (swing > 0.001f) {
			float swingArc = (float) Math.sin(swing * Math.PI);
			out.add(AnimationBone.BODY, 0.06f * swingArc, -0.20f * swingArc, 0f);
			out.add(AnimationBone.RIGHT_ARM, -0.28f * swingArc, -0.14f * swingArc, 0.06f * swingArc);
			out.add(AnimationBone.LEFT_ARM, 0.14f * swingArc, 0.10f * swingArc, -0.05f * swingArc);
		}
	}

	private static void applyPosture(Posture posture, float w, float crouchDipGuard, float timeSec, PoseBuffer out) {
		switch (posture) {
			case NEUTRAL -> {
			}
			case ALERT -> {
				out.add(AnimationBone.BODY, -0.05f * w, 0f, 0f);
				out.add(AnimationBone.RIGHT_ARM, -0.14f * w, 0f, 0.08f * w);
				out.add(AnimationBone.LEFT_ARM, -0.14f * w, 0f, -0.08f * w);
			}
			case CURIOUS_CROUCH -> {
				addUpperBodyY(out, 0.8f * w * crouchDipGuard);
				out.add(AnimationBone.BODY, 0.16f * w * crouchDipGuard, 0f, 0f);
				out.add(AnimationBone.HEAD, -0.05f * w, 0f, 0.14f * w);
			}
			case RELAXED_SIT -> {
				addUpperBodyY(out, 0.35f * w * crouchDipGuard);
				out.add(AnimationBone.BODY, 0.04f * w, 0f, 0f);
				out.add(AnimationBone.RIGHT_ARM, -0.10f * w, 0f, 0.06f * w);
				out.add(AnimationBone.LEFT_ARM, -0.10f * w, 0f, -0.06f * w);
			}
			case WARMING_HANDS -> {
				float rub = (float) Math.sin(timeSec * 5.0f) * 0.07f * w;
				out.add(AnimationBone.RIGHT_ARM, -0.80f * w + rub, -0.40f * w, 0.05f * w);
				out.add(AnimationBone.LEFT_ARM, -0.80f * w - rub, 0.40f * w, -0.05f * w);
				out.add(AnimationBone.BODY, 0.08f * w, 0f, 0f);
			}
			case TIRED -> {
				addUpperBodyY(out, 0.35f * w * crouchDipGuard);
				out.add(AnimationBone.BODY, 0.10f * w, 0f, 0f);
				out.add(AnimationBone.HEAD, 0.12f * w, 0f, 0.04f * w);
				out.add(AnimationBone.RIGHT_ARM, 0.08f * w, 0f, 0.05f * w);
				out.add(AnimationBone.LEFT_ARM, 0.08f * w, 0f, -0.05f * w);
			}
		}
	}
}
