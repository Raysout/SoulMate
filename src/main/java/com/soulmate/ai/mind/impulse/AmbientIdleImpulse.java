package com.soulmate.ai.mind.impulse;

import com.soulmate.SoulMateMod;
import com.soulmate.ai.bt.leaf.IdleLookAroundNode;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

/**
 * Low-score baseline impulse that keeps the companion calmly looking around or watching the owner
 * whenever no higher-priority impulse wants to act.
 */
public final class AmbientIdleImpulse implements UtilityImpulse {
	public static final Identifier ID = SoulMateMod.id("ambient_idle");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public ImpulseCategory category() {
		return ImpulseCategory.COMFORT;
	}

	@Override
	public ImpulseScore evaluate(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		return ImpulseScore.of(0.20, 12, 0, "calm_idle");
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new IdleLookAroundNode();
	}
}
