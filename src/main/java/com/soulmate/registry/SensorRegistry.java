package com.soulmate.registry;

import com.soulmate.api.bt.CompanionSensor;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class SensorRegistry {
	private final Map<Identifier, CompanionSensor> sensors = new LinkedHashMap<>();

	public void register(CompanionSensor sensor) {
		Objects.requireNonNull(sensor, "sensor");
		if (sensors.containsKey(sensor.id())) {
			throw new IllegalArgumentException("Duplicate CompanionSensor id: " + sensor.id());
		}
		sensors.put(sensor.id(), sensor);
	}

	public List<CompanionSensor> all() {
		return List.copyOf(sensors.values());
	}

	public int size() {
		return sensors.size();
	}
}
