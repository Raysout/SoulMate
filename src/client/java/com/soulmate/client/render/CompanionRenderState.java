package com.soulmate.client.render;

import com.soulmate.api.appearance.SkinModelType;
import com.soulmate.api.mind.ExpressionState;
import com.soulmate.client.skin.AsyncSkinManager;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/**
 * Render state for {@link com.soulmate.core.entity.CompanionEntity}.
 * Intentionally extends {@link HumanoidRenderState} (NOT {@code AvatarRenderState}, which
 * Minecraft 26.3's {@code EntityRenderDispatcher} intercepts and routes to vanilla {@code AvatarRenderer}).
 */
public final class CompanionRenderState extends HumanoidRenderState {
	public Identifier skinTexture = AsyncSkinManager.STEVE_SKIN;
	public SkinModelType skinModelType = SkinModelType.WIDE;
	public boolean femaleModel = false;
	public boolean wearingChestplate = false;

	// Stage 9: Procedural & keyframe animation inputs
	public int entityId = -1;
	public ExpressionState expressionState = ExpressionState.DEFAULT;
	public boolean onGround = true;
	public boolean isSprinting = false;
	public float horizontalSpeed = 0.0f;
	public float verticalVelocity = 0.0f;
	public float bodyYawDeg = 0.0f;
	public boolean guiDollPass = false;

	// Stage 14: 3D overhead reaction thought bubble
	public net.minecraft.network.chat.Component activeThought = null;
}
