package com.soulmate.api.bt;

public interface BtNode {
	BtStatus tick(BtContext ctx);

	/**
	 * Called when a previously RUNNING node finishes or is interrupted by a higher-priority branch.
	 */
	default void onStop(BtContext ctx) {
	}

	default String debugName() {
		return getClass().getSimpleName();
	}
}
