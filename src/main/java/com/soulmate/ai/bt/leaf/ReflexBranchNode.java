package com.soulmate.ai.bt.leaf;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.tactical.CompanionReflex;
import com.soulmate.registry.ReflexRegistry;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * High-priority BT branch evaluating registered {@link CompanionReflex} instincts in priority order.
 * Runs the active reflex action cleanly until completion, then yields control back to normal tasks/following.
 */
public final class ReflexBranchNode implements BtNode {
	private final ReflexRegistry registry;
	private CompanionReflex activeReflex;
	private BtNode activeAction;

	public ReflexBranchNode(ReflexRegistry registry) {
		this.registry = Objects.requireNonNull(registry, "registry");
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		CompanionView view = ctx.companion();
		long now = ctx.gameTime();
		List<CompanionReflex> reflexes = registry.orderedReflexes();

		// Allow a strictly higher-priority reflex (e.g., catching fire) to preempt a lower-priority reflex
		for (int i = 0; i < reflexes.size(); i++) {
			CompanionReflex candidate = reflexes.get(i);
			if (activeReflex != null && candidate.priority() >= activeReflex.priority()) {
				break;
			}
			Optional<BtNode> triggered = candidate.tryTrigger(view, now);
			if (triggered.isPresent()) {
				stopActive(ctx);
				activeReflex = candidate;
				activeAction = triggered.get();
				view.recordTacticalNote("reflex:" + candidate.id().getPath());
				break;
			}
		}

		if (activeAction == null) {
			return BtStatus.FAILURE;
		}

		BtStatus status = activeAction.tick(ctx);
		if (status == BtStatus.RUNNING) {
			return BtStatus.RUNNING;
		}
		stopActive(ctx);
		return status == BtStatus.SUCCESS ? BtStatus.SUCCESS : BtStatus.FAILURE;
	}

	private void stopActive(BtContext ctx) {
		if (activeAction != null) {
			activeAction.onStop(ctx);
			activeAction = null;
		}
		activeReflex = null;
	}

	@Override
	public void onStop(BtContext ctx) {
		stopActive(ctx);
	}
}
