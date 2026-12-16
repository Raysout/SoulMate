package com.soulmate.client.api;

/**
 * Client-side Fabric entrypoint interface for third-party SoulMate addons.
 * Declare under {@code "entrypoints": { "soulmate_client_addon": ["com.example.MyClientAddon"] }} in {@code fabric.mod.json}.
 */
public interface SoulMateClientAddon {
	String ENTRYPOINT_KEY = "soulmate_client_addon";

	void registerClient(SoulMateClientRegistries registries);
}
