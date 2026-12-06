package com.soulmate.client.render.layers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.soulmate.client.compat.gender.WildfireGenderBridge;
import com.soulmate.client.render.CompanionModel;
import com.soulmate.client.render.CompanionRenderState;
import com.soulmate.compat.gender.WildfireGenderCompat;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * Isolated optional compatibility layer for Wildfire's Female Gender Mod ({@code female_gender_mod}).
 * Registered only when {@link WildfireGenderCompat#isBridgeActive()} is true; delegates directly to
 * Female Gender Mod's own {@code GenderLayer} and {@code GenderArmorLayer}.
 */
public final class FemaleGenderCompatLayer extends RenderLayer<CompanionRenderState, CompanionModel> {
	private final RenderLayer<CompanionRenderState, CompanionModel> genderLayer;
	private final RenderLayer<CompanionRenderState, CompanionModel> genderArmorLayer;

	public FemaleGenderCompatLayer(
			RenderLayerParent<CompanionRenderState, CompanionModel> parent,
			EquipmentLayerRenderer equipmentRenderer) {
		super(parent);
		this.genderLayer = WildfireGenderBridge.createGenderLayer(parent);
		this.genderArmorLayer = WildfireGenderBridge.createGenderArmorLayer(parent, equipmentRenderer);
	}

	@Override
	public void submit(
			PoseStack poseStack,
			SubmitNodeCollector submitNodeCollector,
			int packedLight,
			CompanionRenderState state,
			float yRot,
			float xRot) {
		if (!WildfireGenderCompat.isBridgeActive() || !state.femaleModel) {
			return;
		}
		if (genderLayer != null) {
			genderLayer.submit(poseStack, submitNodeCollector, packedLight, state, yRot, xRot);
		}
		if (genderArmorLayer != null) {
			genderArmorLayer.submit(poseStack, submitNodeCollector, packedLight, state, yRot, xRot);
		}
	}
}
