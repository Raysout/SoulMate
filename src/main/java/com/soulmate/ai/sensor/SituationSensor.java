package com.soulmate.ai.sensor;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.CompanionSensor;
import com.soulmate.api.mind.BrainEvent;
import com.soulmate.api.mind.MemoryEvent;
import com.soulmate.api.mind.MemoryEventType;
import com.soulmate.api.mind.PointOfInterest;
import com.soulmate.api.mind.WorldSituation;
import com.soulmate.api.view.MindControl;
import net.minecraft.resources.Identifier;

/**
 * Periodically captures a fresh {@link WorldSituation} snapshot and records notable state transitions
 * into {@link com.soulmate.api.mind.EpisodicMemoryView} for utility impulses and future dialogue/reactions.
 */
public final class SituationSensor implements CompanionSensor {
	public static final Identifier ID = SoulMateMod.id("situation_sensor");
	private static final int INTERVAL_TICKS = 10;

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int intervalTicks() {
		return INTERVAL_TICKS;
	}

	@Override
	public void sense(BtContext ctx) {
		MindControl mind = ctx.companion().mind();
		WorldSituation previous = mind.situation();
		WorldSituation current = ctx.companion().sampleWorldSituation();
		mind.updateSituation(current);

		long now = ctx.gameTime();
		if (current.nearbyPoi().isPresent()) {
			PointOfInterest poi = current.nearbyPoi().get();
			mind.spatialMemory().rememberAnchor(poi.kind(), poi.pos(), now);
		}

		if (previous.updatedGameTime() < 0L) {
			return;
		}

		if (!previous.raining() && current.raining()) {
			mind.recordMemory(MemoryEvent.of(MemoryEventType.WEATHER_CHANGED, "rain_started", now, 4));
			mind.publishEvent(BrainEvent.of(MemoryEventType.WEATHER_CHANGED, "rain_started", now));
		}
		if (current.raining() && !previous.underRoof() && current.underRoof()) {
			mind.recordMemory(MemoryEvent.of(MemoryEventType.SHELTERED_FROM_RAIN, "under_roof", now, 4));
			mind.publishEvent(BrainEvent.of(MemoryEventType.SHELTERED_FROM_RAIN, "under_roof", now));
		}
		if (!previous.nightTime() && current.nightTime()) {
			mind.recordMemory(MemoryEvent.of(MemoryEventType.NIGHT_FELL, "night_started", now, 4));
			mind.publishEvent(BrainEvent.of(MemoryEventType.NIGHT_FELL, "night_started", now));
		}
		if (current.ownerPresent()
				&& previous.ownerPresent()
				&& current.ownerHealthRatio() + 0.12f < previous.ownerHealthRatio()) {
			mind.recordMemory(MemoryEvent.of(MemoryEventType.OWNER_HURT, "owner_took_damage", now, 7));
			mind.publishEvent(BrainEvent.of(MemoryEventType.OWNER_HURT, "owner_took_damage", now));
		}
	}
}
