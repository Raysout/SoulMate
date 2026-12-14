package com.soulmate.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.soulmate.api.appearance.GenderProfile;
import com.soulmate.client.compat.gender.WildfireGenderBridge;
import com.soulmate.client.network.SoulMateClientNetworking;
import com.soulmate.client.skin.AsyncSkinManager;
import com.soulmate.client.ui.CompanionClientResolver;
import com.soulmate.client.ui.CompanionThoughtBubbleTracker;
import com.soulmate.core.component.ProfileComponent;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;

import java.util.List;

/**
 * Full 64x64 player-model renderer supporting classic (wide) and Alex (slim) models,
 * all 6 outer clothing layers, dynamic async skins, and extensible visual layers from {@link CompanionVisualLayerRegistry}.
 */
public final class CompanionEntityRenderer
		extends LivingEntityRenderer<CompanionEntity, CompanionRenderState, CompanionModel> {

	private final CompanionModel wideModel;
	private final CompanionModel slimModel;

	public CompanionEntityRenderer(EntityRendererProvider.Context context) {
		super(context, new CompanionModel(context.bakeLayer(ModelLayers.PLAYER)), 0.5f);
		this.wideModel = this.model;
		this.slimModel = new CompanionModel(context.bakeLayer(ModelLayers.PLAYER_SLIM));

		// Render equipped armor (helmet, chestplate, leggings, boots + trims/glint) in 3D in world and GUI
		this.addLayer(new HumanoidArmorLayer<>(
				this,
				ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), HumanoidModel::new),
				context.getEquipmentRenderer()));

		// Render held tools, weapons, blocks, and food in 3D in the companion's hands
		this.addLayer(new ItemInHandLayer<>(this));

		List<CompanionVisualLayerRegistry.LayerFactory> factories = CompanionVisualLayerRegistry.all();
		for (int i = 0; i < factories.size(); i++) {
			this.addLayer(factories.get(i).create(this, context));
		}
	}

	@Override
	public CompanionRenderState createRenderState() {
		return new CompanionRenderState();
	}

	@Override
	public void extractRenderState(CompanionEntity entity, CompanionRenderState state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTick, this.itemModelResolver);
		state.rightArmPose = entity.getItemHeldByArm(HumanoidArm.RIGHT).isEmpty()
				? HumanoidModel.ArmPose.EMPTY
				: HumanoidModel.ArmPose.ITEM;
		state.leftArmPose = entity.getItemHeldByArm(HumanoidArm.LEFT).isEmpty()
				? HumanoidModel.ArmPose.EMPTY
				: HumanoidModel.ArmPose.ITEM;

		ProfileComponent profile = SoulMateClientNetworking.resolveClientProfile(entity);
		GenderProfile gender = SoulMateRegistriesImpl.instance()
				.genderProfiles()
				.getOrDefault(profile.genderId());

		state.skinTexture = AsyncSkinManager.resolveTexture(profile.skinRef());
		state.skinModelType = profile.skinRef().modelType();
		state.femaleModel = gender.femaleModel();
		state.wearingChestplate = !entity.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
		state.swimAmount = entity.getSwimAmount(partialTick);
		state.isVisuallySwimming = entity.isVisuallySwimming();
		state.isInWater = entity.isInWater();
		state.isPassenger = entity.isPassenger();

		// Stage 9: Clean-room animation inputs (zero custom network packets)
		var delta = entity.getDeltaMovement();
		state.entityId = entity.getId();
		state.expressionState = entity.expressionState();
		state.onGround = entity.onGround();
		state.isSprinting = entity.isSprinting();
		state.horizontalSpeed = (float) Math.hypot(delta.x, delta.z);
		state.verticalVelocity = (float) delta.y;
		state.bodyYawDeg = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
		state.guiDollPass = CompanionClientResolver.isInGuiDollPass();
		state.activeThought = state.guiDollPass ? null : CompanionThoughtBubbleTracker.activeThought(entity.getId());

		WildfireGenderBridge.prepareRenderState(entity, state, partialTick);
	}

	@Override
	protected void setupRotations(CompanionRenderState state, PoseStack poseStack, float bodyRot, float scale) {
		if (state.swimAmount > 0.0f) {
			super.setupRotations(state, poseStack, bodyRot, scale);
			float targetPitch = state.isInWater ? -90.0f - state.xRot : -90.0f;
			float pitch = Mth.lerp(state.swimAmount, 0.0f, targetPitch);
			poseStack.rotateDegrees(Axis.XP, pitch);
			if (state.isVisuallySwimming) {
				poseStack.translate(0.0f, -1.0f, 0.3f);
			}
			return;
		}
		super.setupRotations(state, poseStack, bodyRot, scale);
	}

	@Override
	public void submit(
			CompanionRenderState state,
			PoseStack poseStack,
			SubmitNodeCollector submitNodeCollector,
			CameraRenderState cameraRenderState) {
		this.model = state.skinModelType.isSlim() ? slimModel : wideModel;
		super.submit(state, poseStack, submitNodeCollector, cameraRenderState);
		if (!state.guiDollPass && state.activeThought != null && state.nameTagAttachment != null) {
			submitNodeCollector.submitNameTag(
					poseStack,
					state.nameTagAttachment,
					-12,
					state.activeThought,
					!state.isDiscrete,
					state.lightCoords,
					cameraRenderState);
		}
	}

	@Override
	public Identifier getTextureLocation(CompanionRenderState state) {
		return state.skinTexture;
	}
}
