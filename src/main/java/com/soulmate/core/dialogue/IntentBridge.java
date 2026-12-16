package com.soulmate.core.dialogue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;
import com.soulmate.ai.mind.WaypointMemory;
import com.soulmate.api.dialogue.ActionIntent;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.api.mind.CompanionStance;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.core.entity.CompanionEntity;
import com.soulmate.registry.CompanionTaskRegistry;
import com.soulmate.registry.RequestHandlerRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resilient bridge between LLM / offline text outputs and SoulMate's Behavior Tree / Task / Request system.
 * Handles plain text, pure JSON, markdown-fenced JSON, embedded JSON, broken JSON, unknown actions,
 * locked skills, and parameter clamping without ever throwing into the server tick loop.
 */
public final class IntentBridge {
	private static final Pattern FENCED_JSON = Pattern.compile("```(?:json)?\\s*(\\{[\\s\\S]*?})\\s*```", Pattern.CASE_INSENSITIVE);
	private static final Pattern REPLY_FIELD_FALLBACK = Pattern.compile("\"reply\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

	public enum ValidationStatus {
		VALID,
		NO_ACTION,
		UNKNOWN_ACTION,
		LOCKED_SKILL,
		INVALID_TARGET
	}

	public record ValidationResult(
			ValidationStatus status,
			ActionIntent normalizedIntent,
			List<Identifier> missingSkills,
			String reason) {
		public boolean isExecutable() {
			return status == ValidationStatus.VALID && normalizedIntent.isActionable();
		}
	}

	private IntentBridge() {
	}

	/**
	 * Parses raw model output into a safe {@link DialogueResponse}. Never throws.
	 */
	public static DialogueResponse parseResponse(String rawOutput, String providerId) {
		String provider = providerId != null ? providerId : "unknown";
		if (rawOutput == null || rawOutput.isBlank()) {
			return DialogueResponse.textOnly("", provider);
		}
		String trimmed = rawOutput.trim();

		// 1. Try fenced markdown JSON block first
		Matcher fenced = FENCED_JSON.matcher(trimmed);
		if (fenced.find()) {
			Optional<DialogueResponse> parsed = tryParseJsonObject(fenced.group(1), trimmed, provider);
			if (parsed.isPresent()) {
				return parsed.get();
			}
		}

		// 2. Try raw string as JSON if it starts with '{'
		if (trimmed.startsWith("{")) {
			Optional<DialogueResponse> parsed = tryParseJsonObject(trimmed, trimmed, provider);
			if (parsed.isPresent()) {
				return parsed.get();
			}
		}

		// 3. Try extracting first balanced-ish '{ ... }' block embedded in prose
		int firstBrace = trimmed.indexOf('{');
		int lastBrace = trimmed.lastIndexOf('}');
		if (firstBrace >= 0 && lastBrace > firstBrace) {
			String candidate = trimmed.substring(firstBrace, lastBrace + 1);
			Optional<DialogueResponse> parsed = tryParseJsonObject(candidate, trimmed, provider);
			if (parsed.isPresent()) {
				return parsed.get();
			}
		}

		// 4. Broken/truncated JSON fallback: try regex-extracting "reply" field so user doesn't see raw JSON noise
		Matcher replyMatcher = REPLY_FIELD_FALLBACK.matcher(trimmed);
		if (replyMatcher.find()) {
			String extracted = unescapeJsonString(replyMatcher.group(1));
			return DialogueResponse.textOnly(extracted, provider);
		}

		// 5. Plain text fallback (strip leftover markdown fences if any)
		String cleaned = trimmed.replaceAll("```(?:json)?", "").replace("```", "").trim();
		return DialogueResponse.textOnly(cleaned, provider);
	}

	private static Optional<DialogueResponse> tryParseJsonObject(String jsonText, String fullText, String provider) {
		try {
			JsonElement element = JsonParser.parseString(jsonText);
			if (element == null || !element.isJsonObject()) {
				return Optional.empty();
			}
			JsonObject root = element.getAsJsonObject();
			String reply = readString(root, "reply");
			if (reply.isBlank()) {
				reply = readString(root, "message");
			}
			if (reply.isBlank()) {
				reply = readString(root, "text");
			}
			if (reply.isBlank()) {
				// Use any non-JSON prose before the JSON block if present
				int idx = fullText.indexOf(jsonText);
				if (idx > 0) {
					reply = fullText.substring(0, idx).replaceAll("```(?:json)?", "").trim();
				}
			}

			ActionIntent intent = parseIntent(root);
			return Optional.of(new DialogueResponse(reply, intent, provider));
		} catch (Exception ignored) {
			return Optional.empty();
		}
	}

	private static ActionIntent parseIntent(JsonObject root) {
		JsonObject actionObj = null;
		if (root.has("action")) {
			JsonElement actionEl = root.get("action");
			if (actionEl != null && actionEl.isJsonObject()) {
				actionObj = actionEl.getAsJsonObject();
			} else if (actionEl != null && actionEl.isJsonPrimitive()) {
				String shorthand = actionEl.getAsString().trim().toLowerCase(Locale.ROOT);
				if ("cancel".equals(shorthand) || "stop".equals(shorthand)) {
					return ActionIntent.cancel();
				}
			}
		}
		if (actionObj == null && root.has("intent") && root.get("intent").isJsonObject()) {
			actionObj = root.getAsJsonObject("intent");
		}
		JsonObject source = actionObj != null ? actionObj : root;

		String kindStr = readString(source, "kind");
		if (kindStr.isBlank()) {
			kindStr = readString(source, "type");
		}
		if (kindStr.isBlank() && actionObj == null) {
			kindStr = readString(root, "intent");
		}
		if (kindStr.isBlank()) {
			if (!readString(source, "task").isBlank()) {
				kindStr = "task";
			} else if (!readString(source, "request").isBlank()) {
				kindStr = "request";
			} else if (!readString(source, "stance").isBlank()) {
				kindStr = "stance";
			} else if (!readString(source, "waypoint").isBlank()) {
				kindStr = "waypoint_goto";
			} else {
				return ActionIntent.NONE;
			}
		}

		String normKind = kindStr.trim().toLowerCase(Locale.ROOT);
		Map<String, String> params = readParams(source);
		String rawId = readString(source, "id");
		if (rawId.isBlank()) {
			rawId = readString(source, "task");
		}
		if (rawId.isBlank()) {
			rawId = readString(source, "request");
		}
		String target = readString(source, "target");
		if (target.isBlank()) {
			target = readString(source, "stance");
		}
		if (target.isBlank()) {
			target = readString(source, "waypoint");
		}
		if (target.isBlank() && params.containsKey("target")) {
			target = params.get("target");
		}

		return switch (normKind) {
			case "none", "null", "" -> ActionIntent.NONE;
			case "task", "order" -> {
				Identifier id = parseCompanionIdentifier(rawId);
				yield id != null ? ActionIntent.task(id, params) : new ActionIntent(ActionIntent.Kind.TASK, null, rawId, params);
			}
			case "request", "ask" -> {
				Identifier id = parseCompanionIdentifier(rawId);
				yield id != null ? ActionIntent.request(id, params) : new ActionIntent(ActionIntent.Kind.REQUEST, null, rawId, params);
			}
			case "stance" -> ActionIntent.stance(target.isBlank() ? rawId : target);
			case "cancel", "stop" -> ActionIntent.cancel();
			case "waypoint_goto", "waypoint", "goto" -> ActionIntent.waypointGoto(target.isBlank() ? rawId : target);
			default -> ActionIntent.NONE;
		};
	}

	/**
	 * Validates an {@link ActionIntent} against live registries, unlocked skills, and parameter specs.
	 */
	public static ValidationResult validateIntent(
			ActionIntent intent,
			CompanionTaskRegistry tasks,
			RequestHandlerRegistry requests,
			Set<Identifier> unlockedSkills) {
		if (intent == null || !intent.isActionable()) {
			return new ValidationResult(ValidationStatus.NO_ACTION, ActionIntent.NONE, List.of(), "none");
		}
		Set<Identifier> unlocked = unlockedSkills != null ? unlockedSkills : Set.of();

		return switch (intent.kind()) {
			case NONE -> new ValidationResult(ValidationStatus.NO_ACTION, ActionIntent.NONE, List.of(), "none");
			case CANCEL -> new ValidationResult(ValidationStatus.VALID, ActionIntent.cancel(), List.of(), "ok");
			case STANCE -> {
				String s = intent.target().trim().toLowerCase(Locale.ROOT);
				if (!"follow".equals(s) && !"stay".equals(s) && !"assist".equals(s)) {
					yield new ValidationResult(ValidationStatus.INVALID_TARGET, ActionIntent.NONE, List.of(), "unknown stance: " + s);
				}
				yield new ValidationResult(ValidationStatus.VALID, ActionIntent.stance(s), List.of(), "ok");
			}
			case WAYPOINT_GOTO -> {
				String wp = intent.target().trim();
				if (wp.isEmpty() || wp.length() > 48) {
					yield new ValidationResult(ValidationStatus.INVALID_TARGET, ActionIntent.NONE, List.of(), "invalid waypoint");
				}
				yield new ValidationResult(ValidationStatus.VALID, ActionIntent.waypointGoto(wp), List.of(), "ok");
			}
			case TASK -> {
				if (tasks == null || intent.actionId() == null) {
					yield new ValidationResult(ValidationStatus.UNKNOWN_ACTION, ActionIntent.NONE, List.of(), "missing task id");
				}
				Optional<CompanionTaskDefinition> defOpt = resolveTask(tasks, intent.actionId());
				if (defOpt.isEmpty()) {
					yield new ValidationResult(ValidationStatus.UNKNOWN_ACTION, ActionIntent.NONE, List.of(), "unknown task: " + intent.actionId());
				}
				CompanionTaskDefinition def = defOpt.get();
				List<Identifier> missing = new ArrayList<>();
				for (Identifier reqSkill : def.requiredSkills()) {
					if (!unlocked.contains(reqSkill)) {
						missing.add(reqSkill);
					}
				}
				if (!missing.isEmpty()) {
					yield new ValidationResult(ValidationStatus.LOCKED_SKILL, ActionIntent.NONE, List.copyOf(missing), "locked skill");
				}
				Map<String, String> normalized = def.normalizeParams(intent.params());
				yield new ValidationResult(ValidationStatus.VALID, ActionIntent.task(def.id(), normalized), List.of(), "ok");
			}
			case REQUEST -> {
				if (requests == null || intent.actionId() == null) {
					yield new ValidationResult(ValidationStatus.UNKNOWN_ACTION, ActionIntent.NONE, List.of(), "missing request id");
				}
				Optional<CompanionRequestHandler> handlerOpt = resolveRequest(requests, intent.actionId());
				if (handlerOpt.isEmpty()) {
					yield new ValidationResult(ValidationStatus.UNKNOWN_ACTION, ActionIntent.NONE, List.of(), "unknown request: " + intent.actionId());
				}
				CompanionRequestHandler handler = handlerOpt.get();
				Map<String, String> normalized = handler.normalizeParams(intent.params());
				yield new ValidationResult(ValidationStatus.VALID, ActionIntent.request(handler.id(), normalized), List.of(), "ok");
			}
		};
	}

	/**
	 * Executes a validated {@link ActionIntent} on the Minecraft server thread.
	 */
	public static boolean executeOnServer(ServerPlayer owner, CompanionEntity companion, ValidationResult validation) {
		if (owner == null || companion == null || validation == null || !validation.isExecutable()) {
			return false;
		}
		ActionIntent intent = validation.normalizedIntent();
		return switch (intent.kind()) {
			case NONE -> false;
			case TASK -> companion.issueOrder(owner, intent.actionId(), intent.params());
			case REQUEST -> companion.submitRequest(owner, intent.actionId(), intent.params()).isPresent();
			case STANCE -> companion.setStanceFromOwner(owner, CompanionStance.fromName(intent.target()));
			case CANCEL -> companion.cancelOrders(owner);
			case WAYPOINT_GOTO -> companion.brain().memoryStore().peek(WaypointMemory.TYPE)
					.flatMap(wm -> wm.getWaypoint(intent.target()))
					.map(wp -> companion.gotoWaypoint(owner, wp))
					.orElse(false);
		};
	}

	private static Optional<CompanionTaskDefinition> resolveTask(CompanionTaskRegistry registry, Identifier id) {
		Optional<CompanionTaskDefinition> exact = registry.get(id);
		if (exact.isPresent()) {
			return exact;
		}
		if ("minecraft".equals(id.getNamespace())) {
			return registry.get(SoulMateMod.id(id.getPath()));
		}
		return Optional.empty();
	}

	private static Optional<CompanionRequestHandler> resolveRequest(RequestHandlerRegistry registry, Identifier id) {
		Optional<CompanionRequestHandler> exact = registry.get(id);
		if (exact.isPresent()) {
			return exact;
		}
		if ("minecraft".equals(id.getNamespace())) {
			return registry.get(SoulMateMod.id(id.getPath()));
		}
		return Optional.empty();
	}

	private static Identifier parseCompanionIdentifier(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String trimmed = raw.trim().toLowerCase(Locale.ROOT);
		if (!trimmed.contains(":")) {
			return Identifier.tryParse(SoulMateMod.MOD_ID + ":" + trimmed);
		}
		return Identifier.tryParse(trimmed);
	}

	private static String readString(JsonObject obj, String key) {
		if (obj == null || !obj.has(key)) {
			return "";
		}
		JsonElement el = obj.get(key);
		if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
			return "";
		}
		return el.getAsString().trim();
	}

	private static Map<String, String> readParams(JsonObject obj) {
		Map<String, String> out = new LinkedHashMap<>();
		if (obj != null && obj.has("params") && obj.get("params").isJsonObject()) {
			JsonObject paramsObj = obj.getAsJsonObject("params");
			for (Map.Entry<String, JsonElement> entry : paramsObj.entrySet()) {
				JsonElement v = entry.getValue();
				if (v != null && v.isJsonPrimitive()) {
					out.put(entry.getKey(), v.getAsString());
				}
			}
		}
		return out;
	}

	private static String unescapeJsonString(String raw) {
		return raw.replace("\\\"", "\"")
				.replace("\\n", " ")
				.replace("\\\\", "\\")
				.trim();
	}
}
