package com.soulmate.compat.gender;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Isolated optional compatibility facade for Wildfire's Female Gender Mod
 * ({@code female_gender_mod} 5.0.0+ on Minecraft 26.3).
 * Never imports external mod classes directly; safe to call when the mod is absent.
 */
public final class WildfireGenderCompat {
	/** Official mod ID of Female Gender Mod on Minecraft 26.x (renamed from legacy {@code wildfire_gender}). */
	public static final String MOD_ID = "female_gender_mod";
	private static final boolean MOD_LOADED = detectLoaded();
	private static volatile boolean bridgeActive = false;

	private WildfireGenderCompat() {
	}

	private static boolean detectLoaded() {
		try {
			return FabricLoader.getInstance().isModLoaded(MOD_ID);
		} catch (Throwable ignored) {
			// Safe in pure JUnit environments where FabricLoader is not initialized
			return false;
		}
	}

	/**
	 * Returns {@code true} if {@code female_gender_mod} is installed in Fabric Loader.
	 */
	public static boolean isLoaded() {
		return MOD_LOADED;
	}

	/**
	 * Returns {@code true} only when the client runtime bridge successfully bound to Female Gender Mod's
	 * rendering, physics, and render-state hooks.
	 */
	public static boolean isBridgeActive() {
		return bridgeActive;
	}

	public static void setBridgeActive(boolean active) {
		bridgeActive = active;
	}

	/**
	 * When Wildfire's Female Gender Mod is present AND the runtime bridge initialized cleanly,
	 * the built-in female chest layer yields to avoid double rendering. If the external mod is
	 * absent or incompatible, SoulMate seamlessly falls back to {@code BuiltinFemaleChestLayer}.
	 */
	public static boolean overridesBuiltinFemaleLayer() {
		return bridgeActive;
	}
}
