package com.soulmate.api.dialogue;

import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Objects;

/**
 * Structured companion action intent extracted from a {@link DialogueProvider} response
 * and validated by {@code IntentBridge} before execution on the server thread.
 */
public record ActionIntent(
		Kind kind,
		Identifier actionId,
		String target,
		Map<String, String> params) {

	public enum Kind {
		NONE,
		TASK,
		REQUEST,
		STANCE,
		CANCEL,
		WAYPOINT_GOTO
	}

	public static final ActionIntent NONE = new ActionIntent(Kind.NONE, null, "", Map.of());

	public ActionIntent {
		Objects.requireNonNull(kind, "kind");
		target = target != null ? target.trim() : "";
		params = params != null ? Map.copyOf(params) : Map.of();
	}

	public boolean isActionable() {
		return kind != Kind.NONE;
	}

	public static ActionIntent task(Identifier taskId, Map<String, String> params) {
		return new ActionIntent(Kind.TASK, Objects.requireNonNull(taskId, "taskId"), "", params);
	}

	public static ActionIntent request(Identifier requestId, Map<String, String> params) {
		return new ActionIntent(Kind.REQUEST, Objects.requireNonNull(requestId, "requestId"), "", params);
	}

	public static ActionIntent stance(String stanceName) {
		return new ActionIntent(Kind.STANCE, null, stanceName != null ? stanceName : "", Map.of());
	}

	public static ActionIntent cancel() {
		return new ActionIntent(Kind.CANCEL, null, "", Map.of());
	}

	public static ActionIntent waypointGoto(String waypointName) {
		return new ActionIntent(Kind.WAYPOINT_GOTO, null, waypointName != null ? waypointName : "", Map.of());
	}
}
