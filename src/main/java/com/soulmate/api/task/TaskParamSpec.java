package com.soulmate.api.task;

import java.util.Objects;

/**
 * Declarative parameter schema for a {@link CompanionTaskDefinition}.
 * Drives UI inputs, parameter validation/clamping, and AI Tool Schema generation.
 */
public record TaskParamSpec(
		String name,
		ParamType type,
		String defaultValue,
		int minInt,
		int maxInt,
		String description) {

	public enum ParamType {
		INT,
		BLOCK_OR_TAG,
		STRING
	}

	public TaskParamSpec {
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(type, "type");
		defaultValue = defaultValue != null ? defaultValue : "";
		description = description != null ? description : "";
	}

	public static TaskParamSpec integer(String name, int defaultVal, int min, int max, String description) {
		return new TaskParamSpec(name, ParamType.INT, Integer.toString(defaultVal), min, max, description);
	}

	public static TaskParamSpec blockOrTag(String name, String defaultVal, String description) {
		return new TaskParamSpec(name, ParamType.BLOCK_OR_TAG, defaultVal, 0, 0, description);
	}

	public static TaskParamSpec string(String name, String defaultVal, String description) {
		return new TaskParamSpec(name, ParamType.STRING, defaultVal, 0, 0, description);
	}

	public String normalize(String raw) {
		String trimmed = raw != null ? raw.trim() : "";
		if (trimmed.isEmpty()) {
			trimmed = defaultValue;
		}
		if (type == ParamType.INT) {
			try {
				int parsed = Integer.parseInt(trimmed);
				int clamped = Math.max(minInt, Math.min(maxInt, parsed));
				return Integer.toString(clamped);
			} catch (NumberFormatException e) {
				return defaultValue;
			}
		}
		return trimmed.length() > 96 ? trimmed.substring(0, 96) : trimmed;
	}
}
