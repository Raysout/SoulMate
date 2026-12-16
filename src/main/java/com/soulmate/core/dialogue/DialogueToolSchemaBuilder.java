package com.soulmate.core.dialogue;

import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueToolSpec;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.registry.CompanionTaskRegistry;
import com.soulmate.registry.RequestHandlerRegistry;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Dynamically builds {@link DialogueToolSpec} lists and compact LLM system prompts directly from
 * {@link CompanionTaskRegistry}, {@link RequestHandlerRegistry}, and unlocked skills (Stage 7).
 */
public final class DialogueToolSchemaBuilder {
	private DialogueToolSchemaBuilder() {
	}

	public static List<DialogueToolSpec> buildTools(
			CompanionTaskRegistry taskRegistry,
			RequestHandlerRegistry requestRegistry,
			Set<Identifier> unlockedSkills) {
		Set<Identifier> skills = unlockedSkills != null ? unlockedSkills : Set.of();
		List<DialogueToolSpec> tools = new ArrayList<>();

		if (taskRegistry != null) {
			for (CompanionTaskDefinition task : taskRegistry.all()) {
				if (hasAllSkills(task.requiredSkills(), skills)) {
					tools.add(new DialogueToolSpec(
							"task",
							task.id().toString(),
							task.displayName(),
							task.description(),
							task.parameters()));
				}
			}
		}

		if (requestRegistry != null) {
			for (CompanionRequestHandler req : requestRegistry.all()) {
				tools.add(new DialogueToolSpec(
						"request",
						req.id().toString(),
						req.displayName(),
						req.description(),
						req.parameters()));
			}
		}

		tools.add(new DialogueToolSpec(
				"stance",
				"stance",
				"Set Stance",
				"Change movement stance: follow, stay, or assist",
				List.of(TaskParamSpec.string("target", "follow", "follow | stay | assist"))));

		tools.add(new DialogueToolSpec(
				"cancel",
				"cancel",
				"Cancel Orders",
				"Stop current active order or request",
				List.of()));

		tools.add(new DialogueToolSpec(
				"waypoint_goto",
				"waypoint_goto",
				"Go to Waypoint",
				"Travel to a remembered waypoint by name",
				List.of(TaskParamSpec.string("target", "home", "Waypoint name"))));

		return List.copyOf(tools);
	}

	public static boolean hasAllSkills(Set<Identifier> required, Set<Identifier> unlocked) {
		if (required == null || required.isEmpty()) {
			return true;
		}
		if (unlocked == null || unlocked.isEmpty()) {
			return false;
		}
		return unlocked.containsAll(required);
	}

	public static String buildSystemPrompt(DialogueContext ctx) {
		StringBuilder sb = new StringBuilder(1024);
		sb.append("You are ").append(ctx.companionName())
				.append(", an in-game Minecraft companion for ").append(ctx.ownerName()).append(".\n");
		sb.append("Reply concisely in ").append("ru".equalsIgnoreCase(ctx.languageCode()) ? "Russian" : "English")
				.append(" (1-2 short natural sentences). Stay in character.\n");
		sb.append("Personality: ").append(ctx.personalitySummary())
				.append(" | Bond: ").append(ctx.bondTier());
		if (!ctx.favoriteFood().isBlank()) {
			sb.append(" | Owner favorite food: ").append(ctx.favoriteFood());
		}
		sb.append('\n');
		if (!ctx.stateSummary().isBlank()) {
			sb.append("Current state: ").append(ctx.stateSummary()).append('\n');
		}
		if (!ctx.memorySummary().isBlank()) {
			sb.append("Memory: ").append(ctx.memorySummary()).append('\n');
		}
		if (!ctx.waypoints().isEmpty()) {
			sb.append("Waypoints: ").append(String.join(", ", ctx.waypoints())).append('\n');
		}
		sb.append("Available actions:\n");
		for (DialogueToolSpec tool : ctx.availableTools()) {
			sb.append("- kind=").append(tool.kind())
					.append(", id=").append(tool.id())
					.append(" (").append(tool.description()).append(')');
			if (!tool.parameters().isEmpty()) {
				sb.append(" params=[");
				for (int i = 0; i < tool.parameters().size(); i++) {
					TaskParamSpec p = tool.parameters().get(i);
					if (i > 0) {
						sb.append(", ");
					}
					sb.append(p.name()).append(':').append(p.type().name().toLowerCase());
					if (p.type() == TaskParamSpec.ParamType.INT) {
						sb.append('(').append(p.minInt()).append("..").append(p.maxInt()).append(')');
					}
				}
				sb.append(']');
			}
			sb.append('\n');
		}
		sb.append("Respond ONLY with valid JSON: ")
				.append("{\"reply\":\"<short message>\",\"action\":{\"kind\":\"none|task|request|stance|cancel|waypoint_goto\",\"id\":\"<id or empty>\",\"target\":\"<stance/waypoint or empty>\",\"params\":{}}}.");
		return sb.toString();
	}
}
