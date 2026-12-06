package com.soulmate.api;

/**
 * Fabric entrypoint interface for SoulMate addons.
 * Declare under {@code "entrypoints": { "soulmate_addon": [ "com.example.MyAddon" ] }} in {@code fabric.mod.json}.
 */
@FunctionalInterface
public interface SoulMateAddon {
	String ENTRYPOINT_KEY = "soulmate_addon";

	void register(SoulMateRegistries registries);
}
