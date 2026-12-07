package com.soulmate.api.bt;

public interface BtNode {
	BtStatus tick(BtContext ctx);

	/**
	 * Called when a previously RUNNING node finishes, is cancelled, or is permanently stopped.
	 */
	default void onStop(BtContext ctx) {
	}

	/**
	 * Called when a previously RUNNING node is temporarily preempted by a higher-priority branch
	 * (e.g. reflex or survival heal). Defaults to {@link #onStop(BtContext)}; resumable tasks override
	 * this to halt active locomotion while preserving progress.
	 */
	default void onPause(BtContext ctx) {
		onStop(ctx);
	}

	default String debugName() {
		return getClass().getSimpleName();
	}
}
