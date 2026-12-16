package com.soulmate.ai.mind.progression;

import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.mind.progression.LifeBranchDefinition;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Tracks sliding-window owner activity bursts (default 30 seconds = 600 ticks) so the companion
 * can detect when the player is deeply focused on a task (chopping, mining, farming, building, hunting)
 * and proactively offer/execute cooperative help.
 */
public final class OwnerEngagementTracker {
	public static final long WINDOW_TICKS = 600L; // 30 seconds

	public record ActionSample(BlockPos3i pos, long gameTime) {
	}

	public record EngagementSignal(
			Identifier branchId,
			BlockPos3i lastActionPos,
			int recentActionCount,
			int threshold,
			long lastActionTick) {
	}

	private final Map<Identifier, Deque<ActionSample>> samplesByBranch = new LinkedHashMap<>();

	public void recordOwnerAction(Identifier branchId, BlockPos3i pos, long gameTime) {
		if (branchId == null || pos == null) {
			return;
		}
		Deque<ActionSample> queue = samplesByBranch.computeIfAbsent(branchId, k -> new ArrayDeque<>());
		prune(queue, gameTime);
		queue.addLast(new ActionSample(pos, gameTime));
		while (queue.size() > 32) {
			queue.removeFirst();
		}
	}

	public Optional<EngagementSignal> activeEngagement(long gameTime) {
		return activeEngagement(gameTime, SoulMateConfig.current().progressionAndCoop().proactiveEngagementThreshold());
	}

	public Optional<EngagementSignal> activeEngagement(long gameTime, double thresholdMultiplier) {
		double scale = Double.isFinite(thresholdMultiplier) ? Math.clamp(thresholdMultiplier, 0.5, 3.0) : 1.0;
		EngagementSignal best = null;
		double bestRatio = 0.0;
		for (var entry : samplesByBranch.entrySet()) {
			Deque<ActionSample> queue = entry.getValue();
			prune(queue, gameTime);
			if (queue.isEmpty()) {
				continue;
			}
			int threshold = Math.max(2, (int) Math.round(baseThresholdFor(entry.getKey()) * scale));
			int count = queue.size();
			if (count >= threshold) {
				double ratio = (double) count / threshold;
				ActionSample latest = queue.peekLast();
				if (best == null || ratio > bestRatio || (ratio == bestRatio && latest.gameTime() > best.lastActionTick())) {
					bestRatio = ratio;
					best = new EngagementSignal(entry.getKey(), latest.pos(), count, threshold, latest.gameTime());
				}
			}
		}
		return Optional.ofNullable(best);
	}

	public void clearBranch(Identifier branchId) {
		if (branchId != null) {
			samplesByBranch.remove(branchId);
		}
	}

	public void clearAll() {
		samplesByBranch.clear();
	}

	public static int baseThresholdFor(Identifier branchId) {
		if (LifeBranchDefinition.LUMBERJACK.equals(branchId)) {
			return 4;
		}
		if (LifeBranchDefinition.MINER.equals(branchId)) {
			return 6;
		}
		if (LifeBranchDefinition.GARDENER.equals(branchId)) {
			return 4;
		}
		if (LifeBranchDefinition.BUILDER.equals(branchId)) {
			return 6;
		}
		if (LifeBranchDefinition.HUNTER.equals(branchId)) {
			return 3;
		}
		if (LifeBranchDefinition.PROTECTOR.equals(branchId)) {
			return 3;
		}
		return 5;
	}

	private static void prune(Deque<ActionSample> queue, long gameTime) {
		while (!queue.isEmpty() && gameTime - queue.peekFirst().gameTime() > WINDOW_TICKS) {
			queue.removeFirst();
		}
	}
}
