package com.soulmate.client;

import com.soulmate.SoulMateMod;
import net.fabricmc.api.ClientModInitializer;

public final class SoulMateClientMod implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		SoulMateMod.LOGGER.info("SoulMate ({}) client entrypoint initialized.", SoulMateMod.MOD_ID);
	}
}
