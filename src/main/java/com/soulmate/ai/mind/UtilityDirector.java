package com.soulmate.ai.mind;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseCategory;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.PersonalityProfile;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-Java Utility AI director that scores registered {@link UtilityImpulse} candidates and smoothly
 * manages active behavior switching with hysteresis, minimum commit duration, and per-impulse cooldowns.
 */
public final class UtilityDirector {
	public static final double HYSTERESIS_BONUS = 0.15;
	private static final double URGENT_PREEMPT_SCORE = 0.85;
	private static final double URGENT_PREEMPT_MARGIN = 0.25;

	private final List<UtilityImpulse> impulses;
	private final Map<Identifier, Long> cooldownUntil = new HashMap<>();

	private UtilityImpulse activeImpulse;
	private BtNode activeNode;
	private long activeStartedTick = -1L;
	private int activeMinCommitTicks = 0;
	private int activeCooldownTicks = 0;
	private List<ScoredCandidate> lastSnapshot = List.of();
	private String lastDebugSummary = "idle";
	private boolean debugSummaryDirty = false;

	public UtilityDirector(List<UtilityImpulse> impulses) {
		this.impulses = List.copyOf(Objects.requireNonNull(impulses, "impulses"));
	}

	public BtStatus tick(
			BtContext ctx,
			WorldSituation situation,
			MindState mind,
			EpisodicMemoryView memory) {
		long now = ctx.gameTime();
		PersonalityProfile personality = ctx.companion().mind().personality();
		CompanionStance stance = ctx.companion().mind().stance();

		UtilityImpulse bestCandidate = null;
		ImpulseScore bestScore = ImpulseScore.NONE;
		double bestModulated = 0.0;
		double bestEffective = 0.0;
		ImpulseScore activeRawScore = ImpulseScore.NONE;
		double activeModulated = 0.0;
		List<ScoredCandidate> snapshot = new ArrayList<>(impulses.size());

		for (UtilityImpulse impulse : impulses) {
			boolean isCurrent = impulse == activeImpulse;
			if (!isCurrent && isOnCooldown(impulse.id(), now)) {
				continue;
			}
			ImpulseScore evaluated = impulse.evaluate(ctx, situation, mind, memory);
			if (evaluated == null || !evaluated.isEligible()) {
				continue;
			}
			double multiplier = personality != null ? personality.multiplierFor(impulse.category(), mind) : 1.0;
			double stanceBonus = (stance == CompanionStance.ASSIST
					&& (impulse.category() == ImpulseCategory.EXPLORATION
							|| impulse.category() == ImpulseCategory.COMBAT
							|| impulse.category() == ImpulseCategory.PLAYFUL))
					? 0.10
					: 0.0;
			double modulated = Math.max(0.0, Math.min(1.0, evaluated.score() * multiplier + stanceBonus));
			if (modulated <= 0.0) {
				continue;
			}
			if (isCurrent) {
				activeRawScore = evaluated;
				activeModulated = modulated;
			}
			double effective = isCurrent
					? Math.min(1.0 + HYSTERESIS_BONUS, modulated + HYSTERESIS_BONUS)
					: modulated;
			snapshot.add(new ScoredCandidate(impulse.id(), modulated, evaluated.reason()));
			if (effective > bestEffective) {
				bestEffective = effective;
				bestModulated = modulated;
				bestCandidate = impulse;
				bestScore = evaluated;
			}
		}

		// Respect minimum commit time unless the active impulse dropped to 0 or an urgent impulse demands preemption
		if (activeImpulse != null && bestCandidate != activeImpulse && activeRawScore.isEligible()) {
			boolean commitWindowOpen = (now - activeStartedTick) < activeMinCommitTicks;
			boolean urgentPreempt = bestModulated >= URGENT_PREEMPT_SCORE
					&& bestModulated >= activeModulated + URGENT_PREEMPT_MARGIN;
			if (commitWindowOpen && !urgentPreempt) {
				bestCandidate = activeImpulse;
				bestScore = activeRawScore;
			}
		}

		if (bestCandidate != activeImpulse) {
			stopActive(ctx, now);
			if (bestCandidate != null) {
				activeImpulse = bestCandidate;
				activeNode = bestCandidate.createNode(ctx);
				activeStartedTick = now;
				activeMinCommitTicks = bestScore.minCommitTicks();
				activeCooldownTicks = bestScore.cooldownTicks();
			}
		}

		this.lastSnapshot = snapshot;
		this.debugSummaryDirty = true;

		if (activeNode == null) {
			return BtStatus.FAILURE;
		}

		BtStatus status = activeNode.tick(ctx);
		if (status != BtStatus.RUNNING) {
			stopActive(ctx, now);
		}
		return status;
	}

	public void stop(BtContext ctx) {
		stopActive(ctx, ctx.gameTime());
	}

	public Identifier activeImpulseId() {
		return activeImpulse != null ? activeImpulse.id() : null;
	}

	public String debugSummary() {
		if (debugSummaryDirty) {
			updateDebugSummary(lastSnapshot);
			debugSummaryDirty = false;
		}
		return lastDebugSummary;
	}

	private void stopActive(BtContext ctx, long now) {
		if (activeNode != null) {
			activeNode.onStop(ctx);
			activeNode = null;
		}
		if (activeImpulse != null && activeCooldownTicks > 0) {
			cooldownUntil.put(activeImpulse.id(), now + activeCooldownTicks);
		}
		activeImpulse = null;
		activeStartedTick = -1L;
		activeMinCommitTicks = 0;
		activeCooldownTicks = 0;
	}

	private boolean isOnCooldown(Identifier id, long now) {
		Long until = cooldownUntil.get(id);
		return until != null && now < until;
	}

	private void updateDebugSummary(List<ScoredCandidate> snapshot) {
		if (snapshot.isEmpty()) {
			lastDebugSummary = "none";
			return;
		}
		snapshot.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());
		StringBuilder sb = new StringBuilder();
		sb.append(activeImpulse != null ? activeImpulse.id().getPath() : "none").append(" [");
		int limit = Math.min(3, snapshot.size());
		for (int i = 0; i < limit; i++) {
			if (i > 0) {
				sb.append(", ");
			}
			ScoredCandidate c = snapshot.get(i);
			sb.append(c.id().getPath())
					.append('=')
					.append(String.format(Locale.ROOT, "%.2f", c.score()));
		}
		sb.append(']');
		lastDebugSummary = sb.toString();
	}

	private record ScoredCandidate(Identifier id, double score, String reason) {
	}
}
