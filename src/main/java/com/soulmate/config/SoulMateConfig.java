package com.soulmate.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.soulmate.SoulMateMod;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * SoulMate v2 Server/Common configuration persisted at {@code config/soulmate.json} in 7 logical sections:
 * {@code navigation}, {@code survivalAndSafety}, {@code progressionAndCoop}, {@code personalityAndEmotions},
 * {@code reactions}, {@code interactionsAndAnim}, and {@code dialogueAndNlu}.
 * Automatically migrates legacy v1 flat JSON files while keeping all flat accessor methods backward-compatible.
 */
public record SoulMateConfig(
		NavigationConfig navigation,
		SurvivalAndSafetyConfig survivalAndSafety,
		ProgressionAndCoopConfig progressionAndCoop,
		PersonalityAndEmotionsConfig personalityAndEmotions,
		ReactionsConfig reactions,
		InteractionsAndAnimConfig interactionsAndAnim,
		DialogueAndNluConfig dialogueAndNlu) {

	public static final int CONFIG_SCHEMA_VERSION = 2;

	public record NavigationConfig(
			int astarMaxNodes,
			long astarTimeBudgetNanos,
			long globalAstarTimeBudgetNanos,
			double teleportFallbackDistance,
			int shelterScanCacheTicks,
			int poiScanCacheTicks,
			int passivePickupIntervalTicks,
			int exploreSearchRadius,
			int maxExploreSeconds) {
		public static final NavigationConfig DEFAULTS = new NavigationConfig(
				900, 1_200_000L, 2_500_000L, 28.0, 50, 40, 4, 72, 75);

		public NavigationConfig {
			astarMaxNodes = Math.clamp(astarMaxNodes, 150, 4000);
			astarTimeBudgetNanos = Math.clamp(astarTimeBudgetNanos, 200_000L, 5_000_000L);
			globalAstarTimeBudgetNanos = Math.clamp(globalAstarTimeBudgetNanos, 500_000L, 15_000_000L);
			teleportFallbackDistance = clampDouble(teleportFallbackDistance, 12.0, 96.0, 28.0);
			shelterScanCacheTicks = Math.clamp(shelterScanCacheTicks, 10, 200);
			poiScanCacheTicks = Math.clamp(poiScanCacheTicks, 10, 200);
			passivePickupIntervalTicks = Math.clamp(passivePickupIntervalTicks, 2, 20);
			exploreSearchRadius = exploreSearchRadius <= 0 ? 0 : Math.clamp(exploreSearchRadius, 24, 100);
			maxExploreSeconds = Math.clamp(maxExploreSeconds, 15, 180);
		}
	}

	public record SurvivalAndSafetyConfig(
			boolean autoSpawnOnJoin,
			boolean hungerEnabled,
			boolean autoArmorEnabled,
			boolean ownerFriendlyFire,
			boolean allowTerrainModification,
			boolean respectMobGriefing,
			boolean allowAutoContainerAccess,
			boolean allowUnrememberedChestBorrowing,
			int respawnCooldownTicks) {
		public static final SurvivalAndSafetyConfig DEFAULTS = new SurvivalAndSafetyConfig(
				true, true, true, false, false, true, true, false, 100);

		public SurvivalAndSafetyConfig {
			respawnCooldownTicks = Math.clamp(respawnCooldownTicks, 20, 6000);
		}
	}

	public record ProgressionAndCoopConfig(
			boolean zeroStartProgressionEnabled,
			double observationalXpMultiplier,
			double practiceXpMultiplier,
			boolean showLearningMoments,
			boolean proactiveCoopEnabled,
			boolean proactiveCoopInFollowStance,
			double proactiveEngagementThreshold,
			boolean homeDiscoveryEnabled,
			boolean homeComfortRoutinesEnabled) {
		public static final ProgressionAndCoopConfig DEFAULTS = new ProgressionAndCoopConfig(
				true, 1.0, 1.0, true, true, true, 1.0, true, true);

		public ProgressionAndCoopConfig {
			observationalXpMultiplier = clampDouble(observationalXpMultiplier, 0.0, 5.0, 1.0);
			practiceXpMultiplier = clampDouble(practiceXpMultiplier, 0.0, 5.0, 1.0);
			proactiveEngagementThreshold = clampDouble(proactiveEngagementThreshold, 0.5, 3.0, 1.0);
		}
	}

	public record PersonalityAndEmotionsConfig(
			boolean emotionsEnabled,
			double personalityDriftRate,
			double emotionDecayMultiplier,
			boolean allowEmotionalOrderRefusals,
			boolean burnoutDepressionEnabled) {
		public static final PersonalityAndEmotionsConfig DEFAULTS = new PersonalityAndEmotionsConfig(
				true, 1.0, 1.0, true, true);

		public PersonalityAndEmotionsConfig {
			personalityDriftRate = clampDouble(personalityDriftRate, 0.0, 3.0, 1.0);
			emotionDecayMultiplier = clampDouble(emotionDecayMultiplier, 0.2, 3.0, 1.0);
		}
	}

	public record ReactionsConfig(
			boolean environmentReactionsEnabled,
			boolean playerReactionsEnabled,
			double reactionFrequencyMultiplier,
			int reactionGlobalVisualCooldownTicks,
			int reactionGlobalVoiceCooldownTicks,
			int reactionGlobalChatCooldownTicks,
			String reactionThoughtDelivery) {
		public static final ReactionsConfig DEFAULTS = new ReactionsConfig(
				true, true, 1.0, 80, 240, 900, "overhead");

		public ReactionsConfig {
			reactionFrequencyMultiplier = clampDouble(reactionFrequencyMultiplier, 0.0, 3.0, 1.0);
			reactionGlobalVisualCooldownTicks = Math.clamp(reactionGlobalVisualCooldownTicks, 20, 2400);
			reactionGlobalVoiceCooldownTicks = Math.clamp(reactionGlobalVoiceCooldownTicks, 40, 6000);
			reactionGlobalChatCooldownTicks = Math.clamp(reactionGlobalChatCooldownTicks, 100, 12000);
			reactionThoughtDelivery = normalizeThoughtDelivery(reactionThoughtDelivery);
		}
	}

	public record InteractionsAndAnimConfig(
			boolean tactileLmbInteractionsEnabled,
			boolean tactileRequireEmptyHand,
			boolean miniCutscenesEnabled,
			boolean proceduralAnimationsEnabled) {
		public static final InteractionsAndAnimConfig DEFAULTS = new InteractionsAndAnimConfig(
				true, true, true, true);
	}

	public record DialogueAndNluConfig(
			String aiMode,
			boolean nluLocalFirstForCommands,
			boolean nluFuzzyTypoTolerance,
			String aiLocalEndpoint,
			String aiLocalModel,
			String aiApiEndpoint,
			String aiApiModel,
			int aiTimeoutSeconds,
			int aiMaxTokens,
			int aiHistoryTurns) {
		private static final String DEFAULT_LOCAL_ENDPOINT = "http://127.0.0.1:11434/v1/chat/completions";
		private static final String DEFAULT_API_ENDPOINT = "https://api.openai.com/v1/chat/completions";

		public static final DialogueAndNluConfig DEFAULTS = new DialogueAndNluConfig(
				"auto", true, true,
				DEFAULT_LOCAL_ENDPOINT, "llama3.2:3b",
				DEFAULT_API_ENDPOINT, "gpt-4o-mini",
				12, 220, 8);

		public DialogueAndNluConfig {
			aiMode = normalizeAiMode(aiMode);
			aiLocalEndpoint = nonBlankOrDefault(aiLocalEndpoint, DEFAULT_LOCAL_ENDPOINT);
			aiLocalModel = nonBlankOrDefault(aiLocalModel, "llama3.2:3b");
			aiApiEndpoint = nonBlankOrDefault(aiApiEndpoint, DEFAULT_API_ENDPOINT);
			aiApiModel = nonBlankOrDefault(aiApiModel, "gpt-4o-mini");
			aiTimeoutSeconds = Math.clamp(aiTimeoutSeconds, 3, 60);
			aiMaxTokens = Math.clamp(aiMaxTokens, 64, 1024);
			aiHistoryTurns = Math.clamp(aiHistoryTurns, 2, 24);
		}
	}

	public static final SoulMateConfig DEFAULTS = new SoulMateConfig(
			NavigationConfig.DEFAULTS,
			SurvivalAndSafetyConfig.DEFAULTS,
			ProgressionAndCoopConfig.DEFAULTS,
			PersonalityAndEmotionsConfig.DEFAULTS,
			ReactionsConfig.DEFAULTS,
			InteractionsAndAnimConfig.DEFAULTS,
			DialogueAndNluConfig.DEFAULTS);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static volatile SoulMateConfig current = DEFAULTS;

	public SoulMateConfig {
		navigation = navigation != null ? navigation : NavigationConfig.DEFAULTS;
		survivalAndSafety = survivalAndSafety != null ? survivalAndSafety : SurvivalAndSafetyConfig.DEFAULTS;
		progressionAndCoop = progressionAndCoop != null ? progressionAndCoop : ProgressionAndCoopConfig.DEFAULTS;
		personalityAndEmotions = personalityAndEmotions != null ? personalityAndEmotions : PersonalityAndEmotionsConfig.DEFAULTS;
		reactions = reactions != null ? reactions : ReactionsConfig.DEFAULTS;
		interactionsAndAnim = interactionsAndAnim != null ? interactionsAndAnim : InteractionsAndAnimConfig.DEFAULTS;
		dialogueAndNlu = dialogueAndNlu != null ? dialogueAndNlu : DialogueAndNluConfig.DEFAULTS;
	}

	// === Backward-compatible flat accessors (Chapter 1 callers keep working with zero edits) ===
	public int astarMaxNodes() { return navigation.astarMaxNodes(); }
	public long astarTimeBudgetNanos() { return navigation.astarTimeBudgetNanos(); }
	public long globalAstarTimeBudgetNanos() { return navigation.globalAstarTimeBudgetNanos(); }
	public double teleportFallbackDistance() { return navigation.teleportFallbackDistance(); }
	public int shelterScanCacheTicks() { return navigation.shelterScanCacheTicks(); }
	public int poiScanCacheTicks() { return navigation.poiScanCacheTicks(); }
	public int passivePickupIntervalTicks() { return navigation.passivePickupIntervalTicks(); }
	public int exploreSearchRadius() { return navigation.exploreSearchRadius(); }
	public int maxExploreSeconds() { return navigation.maxExploreSeconds(); }

	public boolean autoSpawnOnJoin() { return survivalAndSafety.autoSpawnOnJoin(); }
	public boolean hungerEnabled() { return survivalAndSafety.hungerEnabled(); }
	public boolean autoArmorEnabled() { return survivalAndSafety.autoArmorEnabled(); }
	public boolean ownerFriendlyFire() { return survivalAndSafety.ownerFriendlyFire(); }
	public boolean allowTerrainModification() { return survivalAndSafety.allowTerrainModification(); }
	public boolean respectMobGriefing() { return survivalAndSafety.respectMobGriefing(); }
	public boolean allowAutoContainerAccess() { return survivalAndSafety.allowAutoContainerAccess(); }
	public boolean allowUnrememberedChestBorrowing() { return survivalAndSafety.allowUnrememberedChestBorrowing(); }

	public String aiMode() { return dialogueAndNlu.aiMode(); }
	public String aiLocalEndpoint() { return dialogueAndNlu.aiLocalEndpoint(); }
	public String aiLocalModel() { return dialogueAndNlu.aiLocalModel(); }
	public String aiApiEndpoint() { return dialogueAndNlu.aiApiEndpoint(); }
	public String aiApiModel() { return dialogueAndNlu.aiApiModel(); }
	public int aiTimeoutSeconds() { return dialogueAndNlu.aiTimeoutSeconds(); }
	public int aiMaxTokens() { return dialogueAndNlu.aiMaxTokens(); }
	public int aiHistoryTurns() { return dialogueAndNlu.aiHistoryTurns(); }

	public SoulMateConfig withExploreSearchRadius(int radius) {
		return new SoulMateConfig(
				new NavigationConfig(
						navigation.astarMaxNodes(), navigation.astarTimeBudgetNanos(), navigation.globalAstarTimeBudgetNanos(),
						navigation.teleportFallbackDistance(), navigation.shelterScanCacheTicks(), navigation.poiScanCacheTicks(),
						navigation.passivePickupIntervalTicks(), radius, navigation.maxExploreSeconds()),
				survivalAndSafety, progressionAndCoop, personalityAndEmotions, reactions, interactionsAndAnim, dialogueAndNlu);
	}

	public SoulMateConfig withAllowTerrainModification(boolean allow) {
		return new SoulMateConfig(
				navigation,
				new SurvivalAndSafetyConfig(
						survivalAndSafety.autoSpawnOnJoin(), survivalAndSafety.hungerEnabled(), survivalAndSafety.autoArmorEnabled(),
						survivalAndSafety.ownerFriendlyFire(), allow, survivalAndSafety.respectMobGriefing(),
						survivalAndSafety.allowAutoContainerAccess(), survivalAndSafety.allowUnrememberedChestBorrowing(),
						survivalAndSafety.respawnCooldownTicks()),
				progressionAndCoop, personalityAndEmotions, reactions, interactionsAndAnim, dialogueAndNlu);
	}

	public SoulMateConfig withAiMode(String mode) {
		return new SoulMateConfig(
				navigation, survivalAndSafety, progressionAndCoop, personalityAndEmotions, reactions, interactionsAndAnim,
				new DialogueAndNluConfig(
						mode, dialogueAndNlu.nluLocalFirstForCommands(), dialogueAndNlu.nluFuzzyTypoTolerance(),
						dialogueAndNlu.aiLocalEndpoint(), dialogueAndNlu.aiLocalModel(),
						dialogueAndNlu.aiApiEndpoint(), dialogueAndNlu.aiApiModel(),
						dialogueAndNlu.aiTimeoutSeconds(), dialogueAndNlu.aiMaxTokens(), dialogueAndNlu.aiHistoryTurns()));
	}

	public SoulMateConfig withAiApiProvider(String mode, String endpoint, String model) {
		return new SoulMateConfig(
				navigation, survivalAndSafety, progressionAndCoop, personalityAndEmotions, reactions, interactionsAndAnim,
				new DialogueAndNluConfig(
						mode, dialogueAndNlu.nluLocalFirstForCommands(), dialogueAndNlu.nluFuzzyTypoTolerance(),
						dialogueAndNlu.aiLocalEndpoint(), dialogueAndNlu.aiLocalModel(),
						endpoint, model,
						dialogueAndNlu.aiTimeoutSeconds(), dialogueAndNlu.aiMaxTokens(), dialogueAndNlu.aiHistoryTurns()));
	}

	public static SoulMateConfig current() {
		return current;
	}

	public static void setForTesting(SoulMateConfig config) {
		current = config != null ? config : DEFAULTS;
	}

	public static SoulMateConfig applyJsonAndSave(Path filePath, String rawJson) {
		if (rawJson == null || rawJson.isBlank()) {
			return current;
		}
		try {
			JsonElement parsed = JsonParser.parseString(rawJson);
			if (parsed != null && parsed.isJsonObject()) {
				SoulMateConfig updated = parseJson(parsed.getAsJsonObject());
				current = updated;
				if (filePath != null) {
					saveQuietly(filePath, updated);
				}
				return updated;
			}
		} catch (Exception e) {
			SoulMateMod.LOGGER.warn("Ignoring invalid config update payload: {}", e.getMessage());
		}
		return current;
	}

	public String toJsonString() {
		JsonObject out = new JsonObject();
		out.addProperty("schemaVersion", CONFIG_SCHEMA_VERSION);
		out.add("navigation", GSON.toJsonTree(navigation));
		out.add("survivalAndSafety", GSON.toJsonTree(survivalAndSafety));
		out.add("progressionAndCoop", GSON.toJsonTree(progressionAndCoop));
		out.add("personalityAndEmotions", GSON.toJsonTree(personalityAndEmotions));
		out.add("reactions", GSON.toJsonTree(reactions));
		out.add("interactionsAndAnim", GSON.toJsonTree(interactionsAndAnim));
		out.add("dialogueAndNlu", GSON.toJsonTree(dialogueAndNlu));
		return GSON.toJson(out);
	}

	public static SoulMateConfig loadOrCreate(Path filePath) {
		if (filePath == null) {
			current = DEFAULTS;
			return current;
		}
		if (Files.isRegularFile(filePath)) {
			try (Reader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8)) {
				JsonElement parsed = JsonParser.parseReader(reader);
				if (parsed != null && parsed.isJsonObject()) {
					SoulMateConfig loaded = parseJson(parsed.getAsJsonObject());
					current = loaded;
					saveQuietly(filePath, loaded);
					return loaded;
				}
			} catch (Exception e) {
				SoulMateMod.LOGGER.warn("Failed to read SoulMate config at {}, using defaults: {}", filePath, e.getMessage());
			}
		}
		current = DEFAULTS;
		saveQuietly(filePath, DEFAULTS);
		return current;
	}

	static SoulMateConfig parseJson(JsonObject root) {
		JsonObject nav = objOrFallback(root, "navigation", root);
		JsonObject surv = objOrFallback(root, "survivalAndSafety", root);
		JsonObject prog = objOrFallback(root, "progressionAndCoop", root);
		JsonObject emo = objOrFallback(root, "personalityAndEmotions", root);
		JsonObject react = objOrFallback(root, "reactions", root);
		JsonObject inter = objOrFallback(root, "interactionsAndAnim", root);
		JsonObject dlg = objOrFallback(root, "dialogueAndNlu", root);

		NavigationConfig nDef = NavigationConfig.DEFAULTS;
		NavigationConfig navCfg = new NavigationConfig(
				getInt(nav, "astarMaxNodes", nDef.astarMaxNodes()),
				getLong(nav, "astarTimeBudgetNanos", nDef.astarTimeBudgetNanos()),
				getLong(nav, "globalAstarTimeBudgetNanos", nDef.globalAstarTimeBudgetNanos()),
				getDouble(nav, "teleportFallbackDistance", nDef.teleportFallbackDistance()),
				getInt(nav, "shelterScanCacheTicks", nDef.shelterScanCacheTicks()),
				getInt(nav, "poiScanCacheTicks", nDef.poiScanCacheTicks()),
				getInt(nav, "passivePickupIntervalTicks", nDef.passivePickupIntervalTicks()),
				getInt(nav, "exploreSearchRadius", nDef.exploreSearchRadius()),
				getInt(nav, "maxExploreSeconds", nDef.maxExploreSeconds()));

		SurvivalAndSafetyConfig sDef = SurvivalAndSafetyConfig.DEFAULTS;
		SurvivalAndSafetyConfig survCfg = new SurvivalAndSafetyConfig(
				getBool(surv, "autoSpawnOnJoin", sDef.autoSpawnOnJoin()),
				getBool(surv, "hungerEnabled", sDef.hungerEnabled()),
				getBool(surv, "autoArmorEnabled", sDef.autoArmorEnabled()),
				getBool(surv, "ownerFriendlyFire", sDef.ownerFriendlyFire()),
				getBool(surv, "allowTerrainModification", sDef.allowTerrainModification()),
				getBool(surv, "respectMobGriefing", sDef.respectMobGriefing()),
				getBool(surv, "allowAutoContainerAccess", sDef.allowAutoContainerAccess()),
				getBool(surv, "allowUnrememberedChestBorrowing", sDef.allowUnrememberedChestBorrowing()),
				getInt(surv, "respawnCooldownTicks", sDef.respawnCooldownTicks()));

		ProgressionAndCoopConfig pDef = ProgressionAndCoopConfig.DEFAULTS;
		ProgressionAndCoopConfig progCfg = new ProgressionAndCoopConfig(
				getBool(prog, "zeroStartProgressionEnabled", pDef.zeroStartProgressionEnabled()),
				getDouble(prog, "observationalXpMultiplier", pDef.observationalXpMultiplier()),
				getDouble(prog, "practiceXpMultiplier", pDef.practiceXpMultiplier()),
				getBool(prog, "showLearningMoments", pDef.showLearningMoments()),
				getBool(prog, "proactiveCoopEnabled", pDef.proactiveCoopEnabled()),
				getBool(prog, "proactiveCoopInFollowStance", pDef.proactiveCoopInFollowStance()),
				getDouble(prog, "proactiveEngagementThreshold", pDef.proactiveEngagementThreshold()),
				getBool(prog, "homeDiscoveryEnabled", pDef.homeDiscoveryEnabled()),
				getBool(prog, "homeComfortRoutinesEnabled", pDef.homeComfortRoutinesEnabled()));

		PersonalityAndEmotionsConfig eDef = PersonalityAndEmotionsConfig.DEFAULTS;
		PersonalityAndEmotionsConfig emoCfg = new PersonalityAndEmotionsConfig(
				getBool(emo, "emotionsEnabled", eDef.emotionsEnabled()),
				getDouble(emo, "personalityDriftRate", eDef.personalityDriftRate()),
				getDouble(emo, "emotionDecayMultiplier", eDef.emotionDecayMultiplier()),
				getBool(emo, "allowEmotionalOrderRefusals", eDef.allowEmotionalOrderRefusals()),
				getBool(emo, "burnoutDepressionEnabled", eDef.burnoutDepressionEnabled()));

		ReactionsConfig rDef = ReactionsConfig.DEFAULTS;
		ReactionsConfig reactCfg = new ReactionsConfig(
				getBool(react, "environmentReactionsEnabled", rDef.environmentReactionsEnabled()),
				getBool(react, "playerReactionsEnabled", rDef.playerReactionsEnabled()),
				getDouble(react, "reactionFrequencyMultiplier", rDef.reactionFrequencyMultiplier()),
				getInt(react, "reactionGlobalVisualCooldownTicks", rDef.reactionGlobalVisualCooldownTicks()),
				getInt(react, "reactionGlobalVoiceCooldownTicks", rDef.reactionGlobalVoiceCooldownTicks()),
				getInt(react, "reactionGlobalChatCooldownTicks", rDef.reactionGlobalChatCooldownTicks()),
				getString(react, "reactionThoughtDelivery", rDef.reactionThoughtDelivery()));

		InteractionsAndAnimConfig iDef = InteractionsAndAnimConfig.DEFAULTS;
		InteractionsAndAnimConfig interCfg = new InteractionsAndAnimConfig(
				getBool(inter, "tactileLmbInteractionsEnabled", iDef.tactileLmbInteractionsEnabled()),
				getBool(inter, "tactileRequireEmptyHand", iDef.tactileRequireEmptyHand()),
				getBool(inter, "miniCutscenesEnabled", iDef.miniCutscenesEnabled()),
				getBool(inter, "proceduralAnimationsEnabled", iDef.proceduralAnimationsEnabled()));

		DialogueAndNluConfig dDef = DialogueAndNluConfig.DEFAULTS;
		DialogueAndNluConfig dlgCfg = new DialogueAndNluConfig(
				getString(dlg, "aiMode", dDef.aiMode()),
				getBool(dlg, "nluLocalFirstForCommands", dDef.nluLocalFirstForCommands()),
				getBool(dlg, "nluFuzzyTypoTolerance", dDef.nluFuzzyTypoTolerance()),
				getString(dlg, "aiLocalEndpoint", dDef.aiLocalEndpoint()),
				getString(dlg, "aiLocalModel", dDef.aiLocalModel()),
				getString(dlg, "aiApiEndpoint", dDef.aiApiEndpoint()),
				getString(dlg, "aiApiModel", dDef.aiApiModel()),
				getInt(dlg, "aiTimeoutSeconds", dDef.aiTimeoutSeconds()),
				getInt(dlg, "aiMaxTokens", dDef.aiMaxTokens()),
				getInt(dlg, "aiHistoryTurns", dDef.aiHistoryTurns()));

		return new SoulMateConfig(navCfg, survCfg, progCfg, emoCfg, reactCfg, interCfg, dlgCfg);
	}

	private static void saveQuietly(Path filePath, SoulMateConfig config) {
		try {
			Path parent = filePath.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			JsonObject out = new JsonObject();
			out.addProperty("schemaVersion", CONFIG_SCHEMA_VERSION);
			out.add("navigation", GSON.toJsonTree(config.navigation));
			out.add("survivalAndSafety", GSON.toJsonTree(config.survivalAndSafety));
			out.add("progressionAndCoop", GSON.toJsonTree(config.progressionAndCoop));
			out.add("personalityAndEmotions", GSON.toJsonTree(config.personalityAndEmotions));
			out.add("reactions", GSON.toJsonTree(config.reactions));
			out.add("interactionsAndAnim", GSON.toJsonTree(config.interactionsAndAnim));
			out.add("dialogueAndNlu", GSON.toJsonTree(config.dialogueAndNlu));
			try (Writer writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
				GSON.toJson(out, writer);
			}
		} catch (IOException e) {
			SoulMateMod.LOGGER.warn("Failed to write SoulMate config at {}: {}", filePath, e.getMessage());
		}
	}

	private static JsonObject objOrFallback(JsonObject root, String key, JsonObject fallback) {
		if (root.has(key) && root.get(key).isJsonObject()) {
			return root.getAsJsonObject(key);
		}
		return fallback;
	}

	private static int getInt(JsonObject obj, String key, int def) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsInt() : def;
	}

	private static long getLong(JsonObject obj, String key, long def) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsLong() : def;
	}

	private static double getDouble(JsonObject obj, String key, double def) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsDouble() : def;
	}

	private static boolean getBool(JsonObject obj, String key, boolean def) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : def;
	}

	private static String getString(JsonObject obj, String key, String def) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : def;
	}

	private static double clampDouble(double value, double min, double max, double fallback) {
		if (!Double.isFinite(value)) {
			return fallback;
		}
		return Math.max(min, Math.min(max, value));
	}

	private static String nonBlankOrDefault(String raw, String fallback) {
		return raw != null && !raw.isBlank() ? raw.trim() : fallback;
	}

	private static String normalizeAiMode(String raw) {
		if (raw == null || raw.isBlank()) {
			return "auto";
		}
		String lower = raw.trim().toLowerCase(Locale.ROOT);
		return switch (lower) {
			case "auto", "local", "api", "offline" -> lower;
			default -> "auto";
		};
	}

	private static String normalizeThoughtDelivery(String raw) {
		if (raw == null || raw.isBlank()) {
			return "overhead";
		}
		String lower = raw.trim().toLowerCase(Locale.ROOT);
		return switch (lower) {
			case "overhead", "actionbar", "chat", "off" -> lower;
			default -> "overhead";
		};
	}
}
