package com.soulmate.ai.mind;

import com.soulmate.api.mind.MemoryConsolidationContext;
import com.soulmate.api.mind.MemoryConsolidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public final class MemoryConsolidationPipeline {
	private static final Logger LOGGER = LoggerFactory.getLogger("soulmate/memory");

	private MemoryConsolidationPipeline() {
	}

	public static void run(
			MemoryStore store,
			List<MemoryConsolidator> consolidators,
			MemoryConsolidationContext ctx) {
		if (store == null || ctx == null) {
			return;
		}
		if (consolidators != null) {
			for (int i = 0; i < consolidators.size(); i++) {
				MemoryConsolidator consolidator = consolidators.get(i);
				try {
					consolidator.consolidate(ctx);
				} catch (Exception ex) {
					LOGGER.warn("MemoryConsolidator '{}' failed: {}", consolidator.id(), ex.getMessage());
				}
			}
		}
		store.onConsolidate(ctx);
	}
}
