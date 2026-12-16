package com.soulmate.anim;

import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.ExpressionMood;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.api.mind.Gesture;
import com.soulmate.api.mind.Posture;
import com.soulmate.core.anim.AnimationBone;
import com.soulmate.core.anim.AnimationClip;
import com.soulmate.core.anim.BoneTransform;
import com.soulmate.core.anim.CompanionAnimState;
import com.soulmate.core.anim.CompanionAnimationClipRegistry;
import com.soulmate.core.anim.PoseBuffer;
import com.soulmate.core.anim.ProceduralAnimationEngine;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class Stage9AnimationEngineTest {

	@BeforeEach
	void setUp() {
		CompanionAnimationClipRegistry.registerDefaults();
		CompanionAnimationClipRegistry.replaceResourcePackClips(Map.of());
		CompanionAnimState.clearAll();
	}

	@AfterEach
	void tearDown() {
		CompanionAnimationClipRegistry.replaceResourcePackClips(Map.of());
		CompanionAnimState.clearAll();
	}

	@Test
	void parsesResourcePackJsonClipAndSamplesSmoothly() {
		String json = """
				{
				  "duration": 1.0,
				  "looping": false,
				  "bones": {
				    "right_arm": [
				      { "time": 0.0, "rot": [0.0, 0.0, 0.0], "easing": "linear" },
				      { "time": 1.0, "rot": [-2.0, 0.4, 0.2], "pos": [0.0, -1.0, 0.0], "easing": "linear" }
				    ]
				  }
				}
				""";
		Identifier clipId = SoulMateMod.id("custom_salute");
		AnimationClip clip = AnimationClip.fromJson(clipId, JsonParser.parseString(json).getAsJsonObject());
		assertEquals(1.0f, clip.durationSeconds(), 0.001f);
		assertFalse(clip.looping());

		PoseBuffer buf = new PoseBuffer();
		clip.sample(0.5f, 1.0f, buf);
		BoneTransform arm = buf.get(AnimationBone.RIGHT_ARM);
		assertEquals(-1.0f, arm.xRot(), 0.01f);
		assertEquals(0.2f, arm.yRot(), 0.01f);
		assertEquals(-0.5f, arm.yOff(), 0.01f);
	}

	@Test
	void resourcePackClipOverridesBuiltInGestureClip() {
		Identifier waveId = CompanionAnimationClipRegistry.gestureClipId(Gesture.WAVE);
		assertTrue(CompanionAnimationClipRegistry.get(waveId).isPresent());

		String overrideJson = """
				{
				  "duration": 0.5,
				  "looping": false,
				  "bones": {
				    "left_arm": [
				      { "time": 0.0, "rot": [-1.5, 0.0, 0.0] },
				      { "time": 0.5, "rot": [-1.5, 0.0, 0.0] }
				    ]
				  }
				}
				""";
		AnimationClip overrideClip = AnimationClip.fromJson(waveId, JsonParser.parseString(overrideJson).getAsJsonObject());
		CompanionAnimationClipRegistry.replaceResourcePackClips(Map.of(waveId, overrideClip));

		AnimationClip resolved = CompanionAnimationClipRegistry.get(waveId).orElseThrow();
		assertEquals(0.5f, resolved.durationSeconds(), 0.001f);
		PoseBuffer buf = new PoseBuffer();
		resolved.sample(0.25f, 1.0f, buf);
		assertEquals(-1.5f, buf.get(AnimationBone.LEFT_ARM).xRot(), 0.01f);
	}

	@Test
	void smoothDampingForWalkSprintTurnBankAndLandingSpring() {
		CompanionAnimState state = CompanionAnimState.getOrCreate(42);

		// Initialize grounded idle
		state.update(new CompanionAnimState.Inputs(0f, 0f, 0f, 0f, true, false, false, 0f, 0f, ExpressionState.DEFAULT));
		assertEquals(0f, state.walkWeight(), 0.001f);

		// Accelerate & turn while sprinting
		for (int tick = 1; tick <= 12; tick++) {
			state.update(new CompanionAnimState.Inputs(
					tick, 0.28f, 0f, tick * 12.0f, true, false, true, 0f, 0f, ExpressionState.DEFAULT));
		}
		assertTrue(state.walkWeight() > 0.7f, "walkWeight should ramp smoothly");
		assertTrue(state.sprintLean() > 0.7f, "sprintLean should ramp smoothly");
		assertTrue(Math.abs(state.turnBank()) > 0.25f, "turnBank should react to yaw velocity");

		// Jump (airborne) then land (touchdown impulse)
		state.update(new CompanionAnimState.Inputs(13f, 0.2f, 0.42f, 144f, false, false, false, 0f, 0f, ExpressionState.DEFAULT));
		state.update(new CompanionAnimState.Inputs(16f, 0.2f, -0.55f, 144f, false, false, false, 0f, 0f, ExpressionState.DEFAULT));
		assertTrue(state.airborneWeight() > 0.5f, "airborneWeight should rise mid-jump");

		state.update(new CompanionAnimState.Inputs(17f, 0.1f, -0.55f, 144f, true, false, false, 0f, 0f, ExpressionState.DEFAULT));
		assertTrue(state.landingImpact() > 0.4f, "landingImpact should trigger on touchdown");

		// Landing impact decays smoothly back toward 0
		float initialImpact = state.landingImpact();
		for (int tick = 18; tick <= 35; tick++) {
			state.update(new CompanionAnimState.Inputs(tick, 0f, 0f, 144f, true, false, false, 0f, 0f, ExpressionState.DEFAULT));
		}
		assertTrue(state.landingImpact() < initialImpact * 0.15f, "landingImpact should decay smoothly");
	}

	@Test
	void proceduralEngineAppliesBreathingPostureGestureAndClampsBounds() {
		CompanionAnimState state = CompanionAnimState.getOrCreate(99);
		ExpressionState expr = new ExpressionState(Posture.CURIOUS_CROUCH, Gesture.WAVE, ExpressionMood.HAPPY);

		CompanionAnimState.Inputs lastInputs = null;
		for (int tick = 0; tick <= 15; tick++) {
			lastInputs = new CompanionAnimState.Inputs(tick, 0.05f, 0f, 0f, true, false, false, 0f, 0.5f, expr);
			state.update(lastInputs);
		}

		PoseBuffer pose = new PoseBuffer();
		ProceduralAnimationEngine.evaluate(state, lastInputs, pose);

		// Right arm should be raised by WAVE gesture clip
		assertTrue(pose.get(AnimationBone.RIGHT_ARM).xRot() < -1.2f, "WAVE gesture should lift right arm");
		// Body pitch & roll stay strictly within safe armor/female-chest bounds
		BoneTransform body = pose.get(AnimationBone.BODY);
		assertTrue(body.xRot() >= -0.45f && body.xRot() <= 0.55f);
		assertTrue(body.zRot() >= -0.35f && body.zRot() <= 0.35f);
		// Head additive yaw stays small so Look-Before-Act gaze is preserved
		assertTrue(Math.abs(pose.get(AnimationBone.HEAD).yRot()) <= 0.50f);
		assertTrue(Float.isFinite(body.yOff()));
	}
}
