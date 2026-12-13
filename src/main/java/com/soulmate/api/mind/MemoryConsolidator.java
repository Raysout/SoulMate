package com.soulmate.api.mind;

import net.minecraft.resources.Identifier;

public interface MemoryConsolidator {
	Identifier id();

	default int priority() {
		return 100;
	}

	void consolidate(MemoryConsolidationContext ctx);
}
