package com.soulmate.api.dialogue;

import com.soulmate.api.task.TaskParamSpec;

import java.util.List;
import java.util.Objects;

/**
 * Auto-generated action tool descriptor exposed to {@link DialogueProvider}s.
 * Derived dynamically from {@code CompanionTaskRegistry}, {@code RequestHandlerRegistry}, and built-in controls.
 */
public record DialogueToolSpec(
		String kind,
		String id,
		String displayName,
		String description,
		List<TaskParamSpec> parameters) {

	public DialogueToolSpec {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(id, "id");
		displayName = displayName != null ? displayName : id;
		description = description != null ? description : "";
		parameters = parameters != null ? List.copyOf(parameters) : List.of();
	}
}
