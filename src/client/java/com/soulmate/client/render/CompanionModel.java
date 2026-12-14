package com.soulmate.client.render;

import com.soulmate.client.anim.CompanionModelAnimator;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Full 64x64 player-compatible humanoid model backed by {@code ModelLayers.PLAYER} (wide)
 * or {@code ModelLayers.PLAYER_SLIM} (slim), keeping all 6 outer skin layers visible
 * ({@code hat}, {@code jacket}, {@code left_sleeve}, {@code right_sleeve}, {@code left_pants}, {@code right_pants}).
 */
public final class CompanionModel extends HumanoidModel<CompanionRenderState> {
	public final ModelPart jacket;
	public final ModelPart leftSleeve;
	public final ModelPart rightSleeve;
	public final ModelPart leftPants;
	public final ModelPart rightPants;

	public CompanionModel(ModelPart root) {
		super(root, RenderTypes::entityTranslucent);
		this.jacket = this.body.getChild("jacket");
		this.leftSleeve = this.leftArm.getChild("left_sleeve");
		this.rightSleeve = this.rightArm.getChild("right_sleeve");
		this.leftPants = this.leftLeg.getChild("left_pants");
		this.rightPants = this.rightLeg.getChild("right_pants");
	}

	@Override
	public void setupAnim(CompanionRenderState state) {
		super.setupAnim(state);
		CompanionModelAnimator.applyToModel(this, state);
		this.hat.visible = true;
		this.jacket.visible = true;
		this.leftSleeve.visible = true;
		this.rightSleeve.visible = true;
		this.leftPants.visible = true;
		this.rightPants.visible = true;
	}
}
