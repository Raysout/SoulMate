package com.soulmate.client.render.layers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.soulmate.client.render.CompanionModel;
import com.soulmate.client.render.CompanionRenderState;
import com.soulmate.compat.gender.WildfireGenderCompat;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * Isolated optional compatibility layer for Wildfire's Female Gender Mod.
 * Registered only when {@link WildfireGenderCompat#isLoaded()} is true.
 */
public final class FemaleGenderCompatLayer extends RenderLayer<CompanionRenderState, CompanionModel> {
	private final BuiltinFemaleChestLayer fallbackLayer;

	public FemaleGenderCompatLayer(RenderLayerParent<CompanionRenderState, CompanionModel> parent) {
		super(parent);
		this.fallbackLayer = new BuiltinFemaleChestLayer(parent);
	}

	@Override
	public void submit(
			PoseStack poseStack,
			SubmitNodeCollector submitNodeCollector,
			int packedLight,
			CompanionRenderState state,
			float yRot,
			float xRot) {
		if (!WildfireGenderCompat.isLoaded() || !state.femaleModel || state.wearingChestplate || state.isInvisible) {
			return;
		}
		fallbackLayer.submit(poseStack, submitNodeCollector, packedLight, state, yRot, xRot);
	}
}
