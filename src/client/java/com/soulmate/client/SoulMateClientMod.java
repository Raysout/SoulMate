package com.soulmate.client;

import com.soulmate.SoulMateMod;
import com.soulmate.client.render.CompanionEntityRenderer;
import com.soulmate.core.entity.SoulMateEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class SoulMateClientMod implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(SoulMateEntities.COMPANION, CompanionEntityRenderer::new);
		SoulMateMod.LOGGER.info("SoulMate ({}) client entrypoint initialized.", SoulMateMod.MOD_ID);
	}
}
