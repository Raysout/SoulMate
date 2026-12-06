package com.soulmate.client.render;

import com.soulmate.core.entity.CompanionEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/**
 * Minimal Stage 1 humanoid renderer for {@link CompanionEntity}.
 * Will be extended with AsyncSkinManager and CompanionVisualLayerRegistry in Stage 2.
 */
public final class CompanionEntityRenderer
		extends HumanoidMobRenderer<CompanionEntity, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {

	private static final Identifier DEFAULT_SKIN =
			Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png");

	public CompanionEntityRenderer(EntityRendererProvider.Context context) {
		super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5f);
	}

	@Override
	public HumanoidRenderState createRenderState() {
		return new HumanoidRenderState();
	}

	@Override
	public Identifier getTextureLocation(HumanoidRenderState state) {
		return DEFAULT_SKIN;
	}
}
