package com.soulmate.ai.bt.engine;

import com.soulmate.api.bt.BtStatus;
import net.minecraft.resources.Identifier;

public final class BtDebugger {
	private Identifier activeBranchId;
	private String activeNodeName = "none";
	private BtStatus lastStatus = BtStatus.FAILURE;
	private long lastTickGameTime = -1L;
	private long lastDeltaTicks = 0L;
	private int currentLodInterval = 4;

	public void recordTick(
			Identifier activeBranchId,
			String activeNodeName,
			BtStatus status,
			long gameTime,
			long deltaTicks,
			int lodInterval) {
		this.activeBranchId = activeBranchId;
		this.activeNodeName = activeNodeName != null ? activeNodeName : "none";
		this.lastStatus = status != null ? status : BtStatus.FAILURE;
		this.lastTickGameTime = gameTime;
		this.lastDeltaTicks = deltaTicks;
		this.currentLodInterval = lodInterval;
	}

	public Identifier activeBranchId() {
		return activeBranchId;
	}

	public String activeNodeName() {
		return activeNodeName;
	}

	public BtStatus lastStatus() {
		return lastStatus;
	}

	public long lastTickGameTime() {
		return lastTickGameTime;
	}

	public long lastDeltaTicks() {
		return lastDeltaTicks;
	}

	public int currentLodInterval() {
		return currentLodInterval;
	}
}
