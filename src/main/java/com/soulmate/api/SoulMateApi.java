package com.soulmate.api;

import java.util.Objects;

/**
 * Public entry point for SoulMate Addon API v1.0.
 * Provides semantic version checking and read-only access to all registered tasks, requests,
 * skills, dialogue providers, memory modules, and appearance profiles.
 */
public final class SoulMateApi {
	private static volatile SoulMateRegistriesView registriesView = SoulMateRegistriesView.EMPTY;

	private SoulMateApi() {
	}

	public static SoulMateApiVersion version() {
		return SoulMateApiVersion.CURRENT;
	}

	public static SoulMateRegistriesView registries() {
		return registriesView;
	}

	/**
	 * Internal bootstrap hook invoked once by SoulMate during common initialization.
	 */
	public static void bindRegistriesView(SoulMateRegistriesView view) {
		registriesView = Objects.requireNonNull(view, "view");
	}
}
