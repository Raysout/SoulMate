package com.soulmate.ai.bt.composite;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Evaluates branches in priority order on every tick.
 * If a higher-priority branch becomes active while a lower-priority branch was RUNNING,
 * the lower-priority branch is cleanly interrupted via {@link BtNode#onStop(BtContext)}.
 */
public final class PrioritySelectorNode implements BtNode {
	public record Entry(Identifier id, int priority, BtNode node) {
	}

	private final List<Entry> entries;
	private int runningIndex = -1;
	private Identifier lastActiveId;
	private String lastActiveNodeName = "none";

	public PrioritySelectorNode(List<Entry> entries) {
		this.entries = List.copyOf(entries);
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		for (int i = 0; i < entries.size(); i++) {
			Entry entry = entries.get(i);
			BtStatus status = entry.node().tick(ctx);
			if (status != BtStatus.FAILURE) {
				if (runningIndex >= 0 && runningIndex != i) {
					if (i < runningIndex) {
						entries.get(runningIndex).node().onPause(ctx);
					} else {
						entries.get(runningIndex).node().onStop(ctx);
					}
				}
				lastActiveId = entry.id();
				lastActiveNodeName = entry.node().debugName();
				if (status == BtStatus.RUNNING) {
					runningIndex = i;
					return BtStatus.RUNNING;
				}
				entry.node().onStop(ctx);
				runningIndex = -1;
				return BtStatus.SUCCESS;
			}
		}
		if (runningIndex >= 0) {
			entries.get(runningIndex).node().onStop(ctx);
			runningIndex = -1;
		}
		lastActiveId = null;
		lastActiveNodeName = "none";
		return BtStatus.FAILURE;
	}

	@Override
	public void onStop(BtContext ctx) {
		if (runningIndex >= 0) {
			entries.get(runningIndex).node().onStop(ctx);
			runningIndex = -1;
		}
	}

	public Identifier lastActiveId() {
		return lastActiveId;
	}

	public String lastActiveNodeName() {
		return lastActiveNodeName;
	}
}
