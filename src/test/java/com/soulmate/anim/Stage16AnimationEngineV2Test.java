package com.soulmate.anim;

import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.core.anim.AnimationBone;
import com.soulmate.core.anim.AnimationClip;
import com.soulmate.core.anim.BoneTransform;
import com.soulmate.core.anim.CompanionAnimState;
import com.soulmate.core.anim.CompanionAnimationClipRegistry;
import com.soulmate.core.anim.PoseBuffer;
import com.soulmate.core.anim.ProceduralAnimationEngine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class Stage16AnimationEngineV2Test {

	@Test
	void all26BuiltinJsonClipsLoadAndSampleSafelyWithinPoseBounds() {
		CompanionAnimationClipRegistry.registerDefaults();
		CompanionAnimationClipRegistry.loadBuiltinJsonClipsFromClasspath();

		assertTrue(CompanionAnimationClipRegistry.size() >= 26,
				"Expected >= 26 clips registered, got " + CompanionAnimationClipRegistry.size());

		PoseBuffer buffer = new PoseBuffer();
		for (String clipName : CompanionAnimationClipRegistry.BUILTIN_JSON_CLIP_NAMES) {
			AnimationClip clip = CompanionAnimationClipRegistry.get(SoulMateMod.id(clipName))
					.orElseThrow(() -> new AssertionError("Missing built-in JSON clip: " + clipName));
			assertTrue(clip.durationSeconds() >= 0.5f, "Clip too short: " + clipName);
			assertNotNull(clip.layer(), "Clip missing layer: " + clipName);

			for (float t = 0f; t <= clip.durationSeconds(); t += 0.25f) {
				buffer.reset();
				clip.sample(t, 1.0f, buffer);
				buffer.clampSafeBounds();
				for (AnimationBone bone : AnimationBone.values()) {
					BoneTransform bt = buffer.get(bone);
					assertTrue(Float.isFinite(bt.xRot()) && Float.isFinite(bt.yRot()) && Float.isFinite(bt.zRot()));
					assertTrue(Float.isFinite(bt.xOff()) && Float.isFinite(bt.yOff()) && Float.isFinite(bt.zOff()));
				}
			}
		}
	}

	@Test
	void layerBoneMaskingAndSyncedClipBlendWorkCleanly() {
		// HEAD_ONLY clip must ignore leg channels even if present in JSON
		AnimationClip headOnly = new AnimationClip(
				SoulMateMod.id("test_head_only"), 1.0f, false,
				AnimationClip.Layer.HEAD_ONLY, 0.2f, 0.2f,
				Map.of(
						AnimationBone.HEAD, List.of(new AnimationClip.Keyframe(0.5f, BoneTransform.rot(0.5f, 0f, 0f), AnimationClip.Easing.LINEAR)),
						AnimationBone.LEFT_LEG, List.of(new AnimationClip.Keyframe(0.5f, BoneTransform.rot(1.0f, 0f, 0f), AnimationClip.Easing.LINEAR))
				));
		PoseBuffer buf = new PoseBuffer();
		headOnly.sample(0.5f, 1.0f, buf);
		assertEquals(0.5f, buf.get(AnimationBone.HEAD).xRot(), 0.01f);
		assertEquals(0.0f, buf.get(AnimationBone.LEFT_LEG).xRot(), 0.0001f);

		// Synced clip channel blends in, evaluates through ProceduralAnimationEngine, and finishes cleanly
		CompanionAnimationClipRegistry.registerDefaults();
		CompanionAnimState state = new CompanionAnimState();
		state.playSyncedClip(SoulMateMod.id("cutscene_hug"), 2.0f, 1.0f);
		state.update(new CompanionAnimState.Inputs(0f, 0f, 0f, 0f, true, false, false, 0f, 0f, ExpressionState.DEFAULT));
		state.update(new CompanionAnimState.Inputs(10f, 0f, 0f, 0f, true, false, false, 0f, 0f, ExpressionState.DEFAULT));
		assertEquals(SoulMateMod.id("cutscene_hug"), state.syncedClipId());

		ProceduralAnimationEngine.evaluate(
				state,
				new CompanionAnimState.Inputs(10f, 0f, 0f, 0f, true, false, false, 0f, 0f, ExpressionState.DEFAULT),
				buf);
		assertTrue(Math.abs(buf.get(AnimationBone.RIGHT_ARM).xRot()) > 0.3f, "cutscene_hug should animate right_arm");
	}
}
