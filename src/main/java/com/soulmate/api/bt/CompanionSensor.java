package com.soulmate.api.bt;

import net.minecraft.resources.Identifier;

/**
 * Periodic world sensor that writes derived facts into the companion's {@link BtBlackboard}.
 */
public interface CompanionSensor {
	Identifier id();

	int intervalTicks();

	void sense(BtContext ctx);
}
