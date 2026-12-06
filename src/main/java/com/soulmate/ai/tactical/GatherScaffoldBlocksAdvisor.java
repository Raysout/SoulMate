package com.soulmate.ai.tactical;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.tactical.TacticalAdvisor;
import com.soulmate.api.tactical.TacticalContext;
import com.soulmate.api.tactical.TacticalPlan;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Core tactical advisor #1: when an elevated goal (such as the top logs of a tall tree or high cliff ore)
 * is unreachable because the companion lacks building blocks for {@code PILLAR_UP}, locates 1-4 safe
 * natural earth blocks nearby to dig as temporary scaffolding before retrying A*.
 */
public final class GatherScaffoldBlocksAdvisor implements TacticalAdvisor {
	public static final Identifier ID = SoulMateMod.id("gather_scaffold_blocks");
	private static final int PRIORITY = 100;
	private static final int MIN_ELEVATION_DELTA = 4;
	private static final int MAX_SCAFFOLD_BLOCKS = 4;
	private static final int SCAFFOLD_SEARCH_RADIUS = 6;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int priority() {
		return PRIORITY;
	}

	@Override
	public Optional<TacticalPlan> advise(TacticalContext ctx) {
		if (ctx.goalTarget() == null || ctx.companion() == null) {
			return Optional.empty();
		}
		int dy = ctx.goalTarget().y() - ctx.companion().blockY();
		if (dy < MIN_ELEVATION_DELTA) {
			return Optional.empty();
		}
		int neededTotal = Math.max(1, Math.min(MAX_SCAFFOLD_BLOCKS, dy - 3));
		int deficit = neededTotal - ctx.availablePlaceBlocks();
		if (deficit <= 0) {
			return Optional.empty();
		}
		Optional<BlockPos3i> earthPos = ctx.companion().findSafeScaffoldSourceBlock(SCAFFOLD_SEARCH_RADIUS);
		if (earthPos.isEmpty()) {
			return Optional.empty();
		}
		BlockPos3i source = earthPos.get();
		return Optional.of(TacticalPlan.gatherScaffold(
				source,
				deficit,
				"gather_scaffold(" + deficit + " earth)",
				() -> new GatherScaffoldActionNode(source, deficit, 1.12)));
	}
}
