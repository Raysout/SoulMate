package com.soulmate.client.render.layers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.soulmate.client.render.CompanionModel;
import com.soulmate.client.render.CompanionRenderState;
import com.soulmate.compat.gender.WildfireGenderCompat;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Built-in female chest render layer mapped directly to the companion's active 64x64 skin torso UV.
 * Automatically hides when wearing chestplate armor (to avoid clipping) or when Wildfire's Female Gender Mod takes over.
 */
public final class BuiltinFemaleChestLayer extends RenderLayer<CompanionRenderState, CompanionModel> {
	private final ModelPart chestRoot;

	public BuiltinFemaleChestLayer(RenderLayerParent<CompanionRenderState, CompanionModel> parent) {
		super(parent);
		this.chestRoot = createLayerDefinition().bakeRoot();
	}

	private static LayerDefinition createLayerDefinition() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();

		// Inner chest geometry using standard 64x64 torso UV (16..28, 20..32)
		root.addOrReplaceChild(
				"chest_inner",
				CubeListBuilder.create()
						.texOffs(19, 20)
						.addBox(-3.5f, 1.5f, -3.5f, 7.0f, 3.5f, 2.0f),
				PartPose.offsetAndRotation(0.0f, 0.25f, 0.35f, -0.22f, 0.0f, 0.0f));

		// Outer jacket overlay matching the skin's second torso layer (16..28, 36..48)
		root.addOrReplaceChild(
				"chest_jacket",
				CubeListBuilder.create()
						.texOffs(19, 36)
						.addBox(-3.5f, 1.5f, -3.5f, 7.0f, 3.5f, 2.0f, new CubeDeformation(0.25f)),
				PartPose.offsetAndRotation(0.0f, 0.25f, 0.35f, -0.22f, 0.0f, 0.0f));

		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void submit(
			PoseStack poseStack,
			SubmitNodeCollector submitNodeCollector,
			int packedLight,
			CompanionRenderState state,
			float yRot,
			float xRot) {
		if (!state.femaleModel || state.wearingChestplate || state.isInvisible) {
			return;
		}
		if (WildfireGenderCompat.overridesBuiltinFemaleLayer()) {
			return;
		}

		poseStack.pushPose();
		getParentModel().body.translateAndRotate(poseStack);
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0f);
		submitNodeCollector.submitModelPart(
				chestRoot,
				poseStack,
				RenderTypes.entityTranslucent(state.skinTexture),
				packedLight,
				overlay,
				null);
		poseStack.popPose();
	}
}
