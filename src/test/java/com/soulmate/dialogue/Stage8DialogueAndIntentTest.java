package com.soulmate.dialogue;

import com.soulmate.SoulMateMod;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.dialogue.ActionIntent;
import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueProvider;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.api.dialogue.DialogueToolSpec;
import com.soulmate.api.dialogue.DialogueTurn;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskParamSpec;
import com.soulmate.core.dialogue.AiSecretResolver;
import com.soulmate.core.dialogue.DialogueHistoryMemory;
import com.soulmate.core.dialogue.DialogueService;
import com.soulmate.core.dialogue.DialogueToolSchemaBuilder;
import com.soulmate.core.dialogue.IntentBridge;
import com.soulmate.core.dialogue.OfflineFallbackProvider;
import com.soulmate.feature.requests.AskForHelpRequest;
import com.soulmate.feature.requests.AskForItemRequest;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.registry.CompanionTaskRegistry;
import com.soulmate.registry.DialogueProviderRegistry;
import com.soulmate.registry.RequestHandlerRegistry;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class Stage8DialogueAndIntentTest {

	@AfterEach
	void tearDown() {
		AiSecretResolver.resetDefaults();
		DialogueService.shutdown();
	}

	private static CompanionTaskRegistry sampleTasks() {
		CompanionTaskRegistry reg = new CompanionTaskRegistry();
		reg.register(ChopWoodTask.definition());
		reg.register(FindFoodTask.definition());
		reg.register(MineBlocksTask.definition());
		reg.register(new CompanionTaskDefinition(
				SoulMateMod.id("deep_mine"),
				"Deep Mine",
				"Requires swift_hands skill",
				List.of(TaskParamSpec.integer("count", 8, 1, 32, "Count")),
				Set.of(SoulMateMod.id("swift_hands")),
				inst -> ctx -> BtStatus.SUCCESS));
		return reg;
	}

	private static RequestHandlerRegistry sampleRequests() {
		RequestHandlerRegistry reg = new RequestHandlerRegistry();
		reg.register(new AskForItemRequest());
		reg.register(new AskForHelpRequest());
		return reg;
	}

	private static DialogueContext sampleContext(String msg, String lang) {
		return new DialogueContext(
				"Luna",
				"Alex",
				"soulmate:female",
				"curious",
				"branch=utility_autonomy, stance=follow",
				"Bond tier: FRIEND; Favorite food: cooked_beef",
				"FRIEND",
				"minecraft:cooked_beef",
				Set.of(SoulMateMod.id("swift_hands")),
				List.of("home|10,64,-5", "mine|120,30,44"),
				DialogueToolSchemaBuilder.buildTools(sampleTasks(), sampleRequests(), Set.of(SoulMateMod.id("swift_hands"))),
				List.of(),
				msg,
				lang);
	}

	// === IntentBridge Parsing Tests ===

	@Test
	void parsePlainTextWithoutAction() {
		DialogueResponse resp = IntentBridge.parseResponse("Привет! Я всегда рядом.", "test");
		assertEquals("Привет! Я всегда рядом.", resp.replyText());
		assertEquals(ActionIntent.Kind.NONE, resp.intent().kind());
		assertFalse(resp.intent().isActionable());
	}

	@Test
	void parsePureJsonWithTaskIntent() {
		String raw = """
				{"reply":"Нарублю 12 брёвен!","action":{"kind":"task","id":"soulmate:chop_wood","params":{"count":12}}}
				""";
		DialogueResponse resp = IntentBridge.parseResponse(raw, "llm");
		assertEquals("Нарублю 12 брёвен!", resp.replyText());
		assertEquals(ActionIntent.Kind.TASK, resp.intent().kind());
		assertEquals(ChopWoodTask.ID, resp.intent().actionId());
		assertEquals("12", resp.intent().params().get("count"));
	}

	@Test
	void parseMarkdownFencedJsonWithProse() {
		String raw = """
				Sure thing!
				```json
				{
				  "reply": "Heading home now.",
				  "action": {
				    "kind": "waypoint_goto",
				    "target": "home"
				  }
				}
				```
				""";
		DialogueResponse resp = IntentBridge.parseResponse(raw, "llm");
		assertEquals("Heading home now.", resp.replyText());
		assertEquals(ActionIntent.Kind.WAYPOINT_GOTO, resp.intent().kind());
		assertEquals("home", resp.intent().target());
	}

	@Test
	void parseBrokenTruncatedJsonGracefullyExtractsReply() {
		String broken = "{\"reply\":\"Иду искать еду!\",\"action\":{\"kind\":\"task\",\"id\":\"soulmate:find_fo";
		DialogueResponse resp = IntentBridge.parseResponse(broken, "llm");
		assertEquals("Иду искать еду!", resp.replyText());
		assertEquals(ActionIntent.Kind.NONE, resp.intent().kind());
	}

	@Test
	void parseCompletelyCorruptJsonNeverThrows() {
		String corrupt = "{not valid json at all ::: ]]]";
		DialogueResponse resp = IntentBridge.parseResponse(corrupt, "llm");
		assertNotNull(resp);
		assertEquals(ActionIntent.Kind.NONE, resp.intent().kind());
		assertFalse(resp.replyText().isBlank());
	}

	@Test
	void parseShorthandCancelAndFlatTaskFormat() {
		DialogueResponse cancelResp = IntentBridge.parseResponse("{\"reply\":\"Stopping\",\"action\":\"cancel\"}", "llm");
		assertEquals(ActionIntent.Kind.CANCEL, cancelResp.intent().kind());

		DialogueResponse flatResp = IntentBridge.parseResponse(
				"{\"reply\":\"Mining!\",\"task\":\"mine_blocks\",\"params\":{\"count\":\"20\",\"target\":\"minecraft:iron_ore\"}}",
				"llm");
		assertEquals(ActionIntent.Kind.TASK, flatResp.intent().kind());
		assertEquals(MineBlocksTask.ID, flatResp.intent().actionId());
		assertEquals("20", flatResp.intent().params().get("count"));
	}

	// === IntentBridge Validation Tests ===

	@Test
	void validateClampsOutOfRangeParams() {
		CompanionTaskRegistry tasks = sampleTasks();
		RequestHandlerRegistry requests = sampleRequests();

		ActionIntent hugeCount = ActionIntent.task(ChopWoodTask.ID, Map.of("count", "99999"));
		IntentBridge.ValidationResult res = IntentBridge.validateIntent(hugeCount, tasks, requests, Set.of());
		assertEquals(IntentBridge.ValidationStatus.VALID, res.status());
		assertTrue(res.isExecutable());
		assertEquals("64", res.normalizedIntent().params().get("count"));

		ActionIntent negativeCount = ActionIntent.task(ChopWoodTask.ID, Map.of("count", "-5"));
		IntentBridge.ValidationResult resNeg = IntentBridge.validateIntent(negativeCount, tasks, requests, Set.of());
		assertEquals(IntentBridge.ValidationStatus.VALID, resNeg.status());
		assertEquals("1", resNeg.normalizedIntent().params().get("count"));
	}

	@Test
	void validateRejectsUnknownActionAndLockedSkill() {
		CompanionTaskRegistry tasks = sampleTasks();
		RequestHandlerRegistry requests = sampleRequests();

		ActionIntent unknown = ActionIntent.task(SoulMateMod.id("fly_to_moon"), Map.of());
		IntentBridge.ValidationResult resUnknown = IntentBridge.validateIntent(unknown, tasks, requests, Set.of());
		assertEquals(IntentBridge.ValidationStatus.UNKNOWN_ACTION, resUnknown.status());
		assertFalse(resUnknown.isExecutable());

		ActionIntent locked = ActionIntent.task(SoulMateMod.id("deep_mine"), Map.of("count", "10"));
		IntentBridge.ValidationResult resLocked = IntentBridge.validateIntent(locked, tasks, requests, Set.of());
		assertEquals(IntentBridge.ValidationStatus.LOCKED_SKILL, resLocked.status());
		assertEquals(List.of(SoulMateMod.id("swift_hands")), resLocked.missingSkills());
		assertFalse(resLocked.isExecutable());

		IntentBridge.ValidationResult resUnlocked = IntentBridge.validateIntent(
				locked, tasks, requests, Set.of(SoulMateMod.id("swift_hands")));
		assertEquals(IntentBridge.ValidationStatus.VALID, resUnlocked.status());
		assertTrue(resUnlocked.isExecutable());
	}

	@Test
	void validateStanceAndWaypointBounds() {
		IntentBridge.ValidationResult okStance = IntentBridge.validateIntent(
				ActionIntent.stance("STAY"), sampleTasks(), sampleRequests(), Set.of());
		assertEquals(IntentBridge.ValidationStatus.VALID, okStance.status());
		assertEquals("stay", okStance.normalizedIntent().target());

		IntentBridge.ValidationResult badStance = IntentBridge.validateIntent(
				ActionIntent.stance("dance"), sampleTasks(), sampleRequests(), Set.of());
		assertEquals(IntentBridge.ValidationStatus.INVALID_TARGET, badStance.status());

		IntentBridge.ValidationResult emptyWp = IntentBridge.validateIntent(
				ActionIntent.waypointGoto("   "), sampleTasks(), sampleRequests(), Set.of());
		assertEquals(IntentBridge.ValidationStatus.INVALID_TARGET, emptyWp.status());
	}

	// === Tool Schema Auto-Generation ===

	@Test
	void toolSchemaFiltersLockedSkillsDynamically() {
		CompanionTaskRegistry tasks = sampleTasks();
		RequestHandlerRegistry requests = sampleRequests();

		List<DialogueToolSpec> withoutSkills = DialogueToolSchemaBuilder.buildTools(tasks, requests, Set.of());
		assertFalse(withoutSkills.stream().anyMatch(t -> t.id().equals("soulmate:deep_mine")));
		assertTrue(withoutSkills.stream().anyMatch(t -> t.id().equals("soulmate:chop_wood")));
		assertTrue(withoutSkills.stream().anyMatch(t -> t.id().equals("soulmate:ask_for_item")));

		List<DialogueToolSpec> withSkills = DialogueToolSchemaBuilder.buildTools(
				tasks, requests, Set.of(SoulMateMod.id("swift_hands")));
		assertTrue(withSkills.stream().anyMatch(t -> t.id().equals("soulmate:deep_mine")));
	}

	// === OfflineFallbackProvider ===

	@Test
	void offlineProviderUnderstandsRussianAndEnglishAndMemory() {
		OfflineFallbackProvider offline = new OfflineFallbackProvider();

		DialogueResponse chopRu = offline.respond(sampleContext("наруби 16 дерева пожалуйста", "ru"));
		assertEquals(ActionIntent.Kind.TASK, chopRu.intent().kind());
		assertEquals(ChopWoodTask.ID, chopRu.intent().actionId());
		assertEquals("16", chopRu.intent().params().get("count"));

		DialogueResponse foodEn = offline.respond(sampleContext("find food 6", "en"));
		assertEquals(ActionIntent.Kind.TASK, foodEn.intent().kind());
		assertEquals(FindFoodTask.ID, foodEn.intent().actionId());
		assertTrue(foodEn.replyText().contains("cooked beef"), "Should reference favorite food from memory");

		DialogueResponse helpRu = offline.respond(sampleContext("помоги мне!", "ru"));
		assertEquals(ActionIntent.Kind.REQUEST, helpRu.intent().kind());
		assertEquals(AskForHelpRequest.ID, helpRu.intent().actionId());

		DialogueResponse stayEn = offline.respond(sampleContext("wait here", "en"));
		assertEquals(ActionIntent.Kind.STANCE, stayEn.intent().kind());
		assertEquals("stay", stayEn.intent().target());

		DialogueResponse homeRu = offline.respond(sampleContext("иди домой", "ru"));
		assertEquals(ActionIntent.Kind.WAYPOINT_GOTO, homeRu.intent().kind());
		assertEquals("home", homeRu.intent().target());
	}

	// === DialogueService Fallback Chain & Mention Extraction ===

	@Test
	void dialogueServiceFallsBackWhenPrimaryProviderFails() throws Exception {
		DialogueProviderRegistry reg = new DialogueProviderRegistry();
		reg.register(new DialogueProvider() {
			@Override public Identifier id() { return SoulMateMod.id("failing_local"); }
			@Override public int priority() { return 5; }
			@Override public String modeKey() { return "local"; }
			@Override public boolean isAvailable() { return true; }
			@Override public DialogueResponse respond(DialogueContext context) {
				throw new RuntimeException("Connection refused");
			}
		});
		reg.register(new OfflineFallbackProvider());

		DialogueResponse res = DialogueService
				.resolveAsync(sampleContext("руби 10 дерева", "ru"), reg, "auto", 5)
				.get(5, TimeUnit.SECONDS);
		assertEquals(OfflineFallbackProvider.ID.toString(), res.providerId());
		assertEquals(ChopWoodTask.ID, res.intent().actionId());
	}

	@Test
	void extractMentionedMessageHandlesPrefixesAndCase() {
		assertEquals("наруби дерева", DialogueService.extractMentionedMessage("@Luna наруби дерева", "Luna"));
		assertEquals("наруби дерева", DialogueService.extractMentionedMessage("@luna, наруби дерева", "Luna"));
		assertEquals("привет", DialogueService.extractMentionedMessage("@LUNA", "Luna"));
		assertNull(DialogueService.extractMentionedMessage("@Other hello", "Luna"));
		assertNull(DialogueService.extractMentionedMessage("@Lunatic hello", "Luna"));
	}

	// === DialogueHistoryMemory Persistence & Secret Resolver ===

	@Test
	void dialogueHistoryRoundTripAndCapacityTrimming() {
		DialogueHistoryMemory mem = new DialogueHistoryMemory();
		for (int i = 0; i < 25; i++) {
			mem.append(i % 2 == 0 ? DialogueTurn.SPEAKER_PLAYER : DialogueTurn.SPEAKER_COMPANION,
					"msg-" + i, "soulmate:offline_fallback");
		}
		assertTrue(mem.consumeDirty());
		assertEquals(DialogueHistoryMemory.MAX_TURNS, mem.recentTurns(50).size());
		String encoded = mem.encode();

		DialogueHistoryMemory restored = new DialogueHistoryMemory();
		restored.decode(encoded);
		assertFalse(restored.consumeDirty());
		assertEquals(DialogueHistoryMemory.MAX_TURNS, restored.recentTurns(50).size());
		assertEquals("msg-24", restored.recentTurns(1).getFirst().text());
		assertTrue(restored.encodeUiSectionJson().contains("msg-24"));
	}

	@Test
	void secretResolverReadsEnvOrLocalFileOnly(@TempDir Path tempDir) throws Exception {
		Path secretFile = tempDir.resolve("soulmate.secret");
		Files.writeString(secretFile, "{\"apiKey\":\"test-local-token\"}", StandardCharsets.UTF_8);

		AiSecretResolver.setForTesting(k -> null, () -> secretFile);
		assertEquals("test-local-token", AiSecretResolver.resolveApiKey().orElseThrow());

		AiSecretResolver.setForTesting(k -> "env-override-token", () -> secretFile);
		assertEquals("env-override-token", AiSecretResolver.resolveApiKey().orElseThrow());
	}
}
