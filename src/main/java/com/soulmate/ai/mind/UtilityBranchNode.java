package com.soulmate.ai.mind;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.registry.UtilityImpulseRegistry;

/**
 * Behavior Tree branch (priority 400) that delegates free-time companion autonomy
 * to {@link UtilityDirector}.
 */
public final class UtilityBranchNode implements BtNode {
	private final UtilityDirector director;

	public UtilityBranchNode(UtilityImpulseRegistry registry) {
		this.director = new UtilityDirector(registry.all());
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		var mind = ctx.companion().mind();
		WorldSituation situation = mind.situation();
		MindState state = mind.state();
		BtStatus status = director.tick(ctx, situation, state, mind.memory());
		mind.reportUtilityDebug(director.debugSummary());
		return status;
	}

	@Override
	public void onStop(BtContext ctx) {
		director.stop(ctx);
		ctx.companion().mind().reportUtilityDebug("preempted");
	}

	@Override
	public String debugName() {
		var active = director.activeImpulseId();
		return active != null ? "Utility:" + active.getPath() : "UtilityBranchNode";
	}
}
