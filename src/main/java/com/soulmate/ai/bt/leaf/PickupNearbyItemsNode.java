package com.soulmate.ai.bt.leaf;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;

public final class PickupNearbyItemsNode implements BtNode {
	private final double radius;

	public PickupNearbyItemsNode(double radius) {
		this.radius = radius;
	}

	@Override
	public BtStatus tick(BtContext ctx) {
		ctx.companion().pickupNearbyItems(radius);
		return BtStatus.SUCCESS;
	}
}
