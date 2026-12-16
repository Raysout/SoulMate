package com.soulmate.client.anim;

import com.soulmate.client.render.CompanionModel;
import com.soulmate.client.render.CompanionRenderState;
import com.soulmate.core.anim.AnimationBone;
import com.soulmate.core.anim.BoneTransform;
import com.soulmate.core.anim.CompanionAnimState;
import com.soulmate.core.anim.CompanionAnimationClipRegistry;
import com.soulmate.core.anim.PoseBuffer;
import com.soulmate.core.anim.ProceduralAnimationEngine;
import net.minecraft.client.model.geom.ModelPart;

/**
 * Thin client-side adapter applying {@link ProceduralAnimationEngine} outputs onto {@link CompanionModel}.
 */
public final class CompanionModelAnimator {
	private static final ThreadLocal<PoseBuffer> SCRATCH = ThreadLocal.withInitial(PoseBuffer::new);

	private CompanionModelAnimator() {
	}

	public static void applyToModel(CompanionModel model, CompanionRenderState state) {
		CompanionAnimationClipRegistry.registerDefaults();
		int animKey = state.guiDollPass ? -(Math.abs(state.entityId) + 100_000) : state.entityId;
		CompanionAnimState anim = CompanionAnimState.getOrCreate(animKey);
		CompanionAnimState.Inputs inputs = new CompanionAnimState.Inputs(
				state.ageInTicks,
				state.guiDollPass ? 0.0f : state.horizontalSpeed,
				state.guiDollPass ? 0.0f : state.verticalVelocity,
				state.guiDollPass ? 0.0f : state.bodyYawDeg,
				state.guiDollPass || state.onGround,
				state.isCrouching,
				!state.guiDollPass && state.isSprinting,
				state.swimAmount,
				state.swingAnimation,
				state.expressionState);
		anim.update(inputs);

		PoseBuffer buffer = SCRATCH.get();
		ProceduralAnimationEngine.evaluate(anim, inputs, buffer);

		applyBone(model.head, buffer.get(AnimationBone.HEAD));
		applyBone(model.body, buffer.get(AnimationBone.BODY));
		applyBone(model.rightArm, buffer.get(AnimationBone.RIGHT_ARM));
		applyBone(model.leftArm, buffer.get(AnimationBone.LEFT_ARM));
		applyBone(model.rightLeg, buffer.get(AnimationBone.RIGHT_LEG));
		applyBone(model.leftLeg, buffer.get(AnimationBone.LEFT_LEG));
	}

	private static void applyBone(ModelPart part, BoneTransform delta) {
		if (part == null || delta == null || delta.isZero()) {
			return;
		}
		part.xRot += delta.xRot();
		part.yRot += delta.yRot();
		part.zRot += delta.zRot();
		part.x += delta.xOff();
		part.y += delta.yOff();
		part.z += delta.zOff();
	}
}
