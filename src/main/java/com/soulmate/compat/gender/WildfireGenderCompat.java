package com.soulmate.compat.gender;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Isolated optional compatibility facade for Wildfire's Female Gender Mod.
 * Never imports external mod classes directly; safe to call when the mod is absent.
 */
public final class WildfireGenderCompat {
	public static final String MOD_ID = "wildfire_gender";
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD_ID);

	private WildfireGenderCompat() {
	}

	public static boolean isLoaded() {
		return LOADED;
	}

	/**
	 * When Wildfire's Female Gender Mod is present and provides its own chest layer hook,
	 * the built-in female layer yields to avoid double rendering.
	 */
	public static boolean overridesBuiltinFemaleLayer() {
		return LOADED;
	}
}
