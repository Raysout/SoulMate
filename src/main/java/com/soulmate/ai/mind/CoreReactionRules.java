package com.soulmate.ai.mind;

import com.soulmate.SoulMateMod;
import com.soulmate.api.CompanionView;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.CompanionEmote;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.ReactionRule;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

import java.util.List;

public final class CoreReactionRules {
	private CoreReactionRules() {
	}

	public static List<ReactionRule> defaults() {
		return List.of(
				rule(SoulMateMod.id("react_weather_rain"), 600L,
						(ev, sit) -> ev.type() == MemoryEventType.WEATHER_CHANGED && sit.raining(),
						(view, ev) -> {
							view.mind().adjustMood(-0.02f);
							view.body().emitEmote(CompanionEmote.RELIEF);
						}),
				rule(SoulMateMod.id("react_owner_hurt"), 160L,
						(ev, sit) -> ev.type() == MemoryEventType.OWNER_HURT,
						(view, ev) -> {
							view.body().emitEmote(CompanionEmote.ALERT);
							view.mind().driftPersonality(0.0f, 0.002f, 0.0f, 0.0f, 0.003f);
						}),
				rule(SoulMateMod.id("react_protected_owner"), 200L,
						(ev, sit) -> ev.type() == MemoryEventType.PROTECTED_OWNER,
						(view, ev) -> {
							view.body().emitEmote(CompanionEmote.HAPPY_HEART);
							view.mind().adjustMood(0.04f);
						}),
				rule(SoulMateMod.id("react_task_completed"), 200L,
						(ev, sit) -> ev.type() == MemoryEventType.TASK_COMPLETED,
						(view, ev) -> {
							view.body().emitEmote(CompanionEmote.HAPPY_HEART);
							view.mind().adjustMood(0.03f);
						}),
				rule(SoulMateMod.id("react_night_fell"), 1200L,
						(ev, sit) -> ev.type() == MemoryEventType.NIGHT_FELL,
						(view, ev) -> {
							view.body().emitEmote(CompanionEmote.ALERT);
							view.mind().driftPersonality(0.0f, 0.0f, 0.0f, 0.0f, 0.002f);
						})
		);
	}

	private static ReactionRule rule(
			Identifier id,
			long cooldownTicks,
			java.util.function.BiPredicate<BrainEvent, WorldSituation> matcher,
			java.util.function.BiConsumer<CompanionView, BrainEvent> action) {
		return new ReactionRule() {
			@Override public Identifier id() { return id; }
			@Override public long cooldownTicks() { return cooldownTicks; }
			@Override public boolean matches(BrainEvent event, WorldSituation situation) { return matcher.test(event, situation); }
			@Override public void react(CompanionView view, BrainEvent event) { action.accept(view, event); }
		};
	}
}
