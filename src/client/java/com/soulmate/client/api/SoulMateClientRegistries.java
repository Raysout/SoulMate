package com.soulmate.client.api;

import com.soulmate.client.render.CompanionVisualLayerRegistry;
import com.soulmate.client.ui.CompanionHudWidgetRegistry;
import com.soulmate.client.ui.CompanionRadialActionRegistry;
import com.soulmate.client.ui.CompanionUiTab;
import com.soulmate.core.anim.AnimationClip;
import net.minecraft.resources.Identifier;

/**
 * Public client-side registration facade passed to {@link SoulMateClientAddon#registerClient(SoulMateClientRegistries)}.
 */
public interface SoulMateClientRegistries {
	void registerUiTab(CompanionUiTab tab);

	void registerHudWidget(CompanionHudWidgetRegistry.HudWidget widget);

	void registerRadialAction(CompanionRadialActionRegistry.RadialAction action);

	void registerVisualLayer(Identifier id, CompanionVisualLayerRegistry.LayerFactory factory);

	void registerAnimationClip(AnimationClip clip);
}
