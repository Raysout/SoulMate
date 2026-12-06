package com.soulmate.api.event;

import com.soulmate.api.CompanionView;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Public lifecycle event hooks for SoulMate and third-party addons.
 */
public final class SoulMateEvents {
	private static final List<Consumer<CompanionView>> COMPANION_SPAWNED = new CopyOnWriteArrayList<>();
	private static final List<Consumer<CompanionView>> COMPANION_DIED = new CopyOnWriteArrayList<>();

	private SoulMateEvents() {
	}

	public static void onCompanionSpawned(Consumer<CompanionView> listener) {
		COMPANION_SPAWNED.add(Objects.requireNonNull(listener, "listener"));
	}

	public static void onCompanionDied(Consumer<CompanionView> listener) {
		COMPANION_DIED.add(Objects.requireNonNull(listener, "listener"));
	}

	public static void fireCompanionSpawned(CompanionView view) {
		for (Consumer<CompanionView> listener : COMPANION_SPAWNED) {
			listener.accept(view);
		}
	}

	public static void fireCompanionDied(CompanionView view) {
		for (Consumer<CompanionView> listener : COMPANION_DIED) {
			listener.accept(view);
		}
	}
}
