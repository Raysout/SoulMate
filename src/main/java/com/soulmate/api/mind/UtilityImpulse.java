package com.soulmate.api.mind;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import net.minecraft.resources.Identifier;

/**
 * Pluggable autonomous behavior evaluated by {@code UtilityDirector} when no reflex, survival emergency,
 * explicit request, or player task is active.
 *
 * <p>Adding a new companion habit, world reaction, or social interaction requires only implementing this
 * interface and registering it via {@code SoulMateRegistries.registerUtilityImpulse(...)} — zero core edits.
 */
public interface UtilityImpulse {
	Identifier id();

	default ImpulseCategory category() {
		return ImpulseCategory.EXPLORATION;
	}

	ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory);

	BtNode createNode(BtContext ctx);
}
