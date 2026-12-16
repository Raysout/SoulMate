package com.soulmate.core.dialogue.nlu;

import com.soulmate.api.dialogue.nlu.ResolvedTarget;
import com.soulmate.api.dialogue.nlu.TargetDomain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 120+ localized RU/EN survival target alias resolver (with oblique Russian stem matching,
 * typo tolerance, and prefix autocomplete suggestions for {@code ChatUiTab} v2 and order parameter screens).
 */
public final class LocalizedTargetResolver {

	private record TargetEntry(
			String canonicalId,
			TargetDomain domain,
			String displayRu,
			String displayEn,
			List<String> aliases) {
	}

	private static final List<TargetEntry> ENTRIES = buildEntries();

	private LocalizedTargetResolver() {
	}

	public static int aliasCount() {
		int sum = 0;
		for (TargetEntry e : ENTRIES) {
			sum += e.aliases().size();
		}
		return sum;
	}

	public static Optional<ResolvedTarget> resolve(String rawText) {
		return resolve(rawText, true);
	}

	public static Optional<ResolvedTarget> resolve(String rawText, boolean fuzzyEnabled) {
		String norm = NluTokenizer.normalize(rawText);
		if (norm.isEmpty()) {
			return Optional.empty();
		}
		List<String> tokens = NluTokenizer.tokenize(norm);
		// Exact / multi-word / stem pass first (longest alias wins for specificity e.g. "темный дуб" > "дуб")
		TargetEntry bestEntry = null;
		String bestAlias = "";
		for (TargetEntry e : ENTRIES) {
			for (String alias : e.aliases()) {
				if (NluTokenizer.matchesPhraseOrFuzzy(norm, tokens, alias, false)) {
					if (alias.length() > bestAlias.length()) {
						bestAlias = alias;
						bestEntry = e;
					}
				}
			}
		}
		if (bestEntry != null) {
			return Optional.of(new ResolvedTarget(
					bestEntry.canonicalId(), bestEntry.domain(), bestAlias, bestEntry.displayRu(), bestEntry.displayEn()));
		}
		// Fuzzy pass (Damerau-Levenshtein <= 1)
		if (fuzzyEnabled) {
			for (TargetEntry e : ENTRIES) {
				for (String alias : e.aliases()) {
					if (NluTokenizer.matchesPhraseOrFuzzy(norm, tokens, alias, true)) {
						return Optional.of(new ResolvedTarget(
								e.canonicalId(), e.domain(), alias, e.displayRu(), e.displayEn()));
					}
				}
			}
		}
		return Optional.empty();
	}

	/**
	 * Resolves a raw parameter string (e.g. in {@code MineBlocksTask} or {@code AskForItemRequest})
	 * into a canonical Minecraft ID/tag if it matches a localized alias; otherwise returns the original string.
	 */
	public static String resolveOrderParamOrKeep(String rawParam) {
		if (rawParam == null || rawParam.isBlank()) {
			return rawParam;
		}
		String trimmed = rawParam.trim();
		if (trimmed.startsWith("#") || trimmed.contains(":")) {
			return trimmed;
		}
		return resolve(trimmed, true).map(ResolvedTarget::canonicalId).orElse(trimmed);
	}

	/**
	 * Returns localized autocomplete display suggestions matching the last typed word prefix.
	 */
	public static List<String> suggestCompletions(String rawInput, boolean russian, int maxResults) {
		String norm = NluTokenizer.normalize(rawInput);
		if (norm.isEmpty()) {
			return List.of();
		}
		List<String> tokens = NluTokenizer.tokenize(norm);
		if (tokens.isEmpty()) {
			return List.of();
		}
		String prefix = tokens.get(tokens.size() - 1);
		if (prefix.length() < 2) {
			return List.of();
		}
		Set<String> suggestions = new LinkedHashSet<>();
		for (TargetEntry e : ENTRIES) {
			String display = russian ? e.displayRu() : e.displayEn();
			String normDisplay = NluTokenizer.normalize(display);
			if (normDisplay.startsWith(prefix)) {
				suggestions.add(display);
			} else {
				for (String alias : e.aliases()) {
					if (alias.startsWith(prefix)) {
						suggestions.add(display);
						break;
					}
				}
			}
			if (suggestions.size() >= maxResults) {
				break;
			}
		}
		return List.copyOf(suggestions);
	}

	private static List<TargetEntry> buildEntries() {
		List<TargetEntry> list = new ArrayList<>();
		// === ORES (12) ===
		add(list, "#minecraft:iron_ores", TargetDomain.ORE, "железная руда", "iron ore",
				"железная руда", "железную руду", "железной руды", "желез", "iron ore", "iron");
		add(list, "#minecraft:coal_ores", TargetDomain.ORE, "уголь", "coal",
				"угольная руда", "уголь", "угля", "угл", "coal ore", "coal");
		add(list, "#minecraft:diamond_ores", TargetDomain.ORE, "алмазы", "diamonds",
				"алмазная руда", "алмазную руду", "алмаз", "diamond ore", "diamond", "diamonds");
		add(list, "#minecraft:gold_ores", TargetDomain.ORE, "золото", "gold",
				"золотая руда", "золот", "gold ore", "gold");
		add(list, "#minecraft:copper_ores", TargetDomain.ORE, "медь", "copper",
				"медная руда", "медь", "меди", "медн", "copper ore", "copper");
		add(list, "#minecraft:redstone_ores", TargetDomain.ORE, "редстоун", "redstone",
				"красный камень", "редстоун", "redstone ore", "redstone");
		add(list, "#minecraft:lapis_ores", TargetDomain.ORE, "лазурит", "lapis",
				"лазурит", "lapis lazuli", "lapis");
		add(list, "#minecraft:emerald_ores", TargetDomain.ORE, "изумруды", "emeralds",
				"изумруд", "emerald ore", "emerald", "emeralds");
		add(list, "minecraft:nether_quartz_ore", TargetDomain.ORE, "кварц", "quartz",
				"кварц", "nether quartz", "quartz");
		add(list, "minecraft:ancient_debris", TargetDomain.ORE, "древние обломки", "ancient debris",
				"древние обломки", "обломк", "незерит", "ancient debris", "netherite", "debris");
		add(list, "minecraft:amethyst_block", TargetDomain.ORE, "аметист", "amethyst",
				"аметист", "amethyst");
		add(list, "minecraft:glowstone", TargetDomain.ORE, "светокамень", "glowstone",
				"светокамен", "глоустоун", "glowstone");

		// === WOOD & LOGS (12) ===
		add(list, "#minecraft:logs", TargetDomain.WOOD, "дерево", "wood",
				"дерев", "бревн", "дров", "лесоматериал", "wood", "logs", "log", "timber", "trees", "tree");
		add(list, "minecraft:oak_log", TargetDomain.WOOD, "дуб", "oak",
				"дубов", "дуб", "дуба", "oak log", "oak");
		add(list, "minecraft:birch_log", TargetDomain.WOOD, "берёза", "birch",
				"берез", "birch log", "birch");
		add(list, "minecraft:spruce_log", TargetDomain.WOOD, "ель", "spruce",
				"елов", "ель", "ели", "елк", "spruce log", "spruce");
		add(list, "minecraft:jungle_log", TargetDomain.WOOD, "тропическое дерево", "jungle wood",
				"тропическ", "джунгл", "jungle log", "jungle");
		add(list, "minecraft:acacia_log", TargetDomain.WOOD, "акация", "acacia",
				"акаци", "acacia log", "acacia");
		add(list, "minecraft:dark_oak_log", TargetDomain.WOOD, "тёмный дуб", "dark oak",
				"темный дуб", "темного дуба", "темн дуб", "dark oak");
		add(list, "minecraft:cherry_log", TargetDomain.WOOD, "вишня", "cherry",
				"вишн", "сакур", "cherry log", "cherry");
		add(list, "minecraft:mangrove_log", TargetDomain.WOOD, "мангровое дерево", "mangrove",
				"мангр", "mangrove");
		add(list, "minecraft:bamboo", TargetDomain.WOOD, "бамбук", "bamboo",
				"бамбук", "bamboo");
		add(list, "minecraft:crimson_stem", TargetDomain.WOOD, "багровый стебель", "crimson",
				"багров", "crimson");
		add(list, "minecraft:warped_stem", TargetDomain.WOOD, "искажённый стебель", "warped",
				"искажен", "warped");

		// === STONE & TERRAIN (12) ===
		add(list, "minecraft:stone", TargetDomain.STONE, "камень", "stone",
				"камен", "камн", "stone", "rock");
		add(list, "minecraft:cobblestone", TargetDomain.STONE, "булыжник", "cobblestone",
				"булыж", "cobblestone", "cobble");
		add(list, "minecraft:deepslate", TargetDomain.STONE, "глубинный сланец", "deepslate",
				"глубинный сланец", "сланец", "сланц", "deepslate");
		add(list, "minecraft:sand", TargetDomain.STONE, "песок", "sand",
				"песок", "песк", "sand");
		add(list, "minecraft:gravel", TargetDomain.STONE, "гравий", "gravel",
				"грави", "gravel");
		add(list, "minecraft:clay", TargetDomain.STONE, "глина", "clay",
				"глин", "clay");
		add(list, "minecraft:dirt", TargetDomain.STONE, "земля", "dirt",
				"земл", "дерн", "dirt", "soil");
		add(list, "minecraft:obsidian", TargetDomain.STONE, "обсидиан", "obsidian",
				"обсидиан", "obsidian");
		add(list, "minecraft:netherrack", TargetDomain.STONE, "незерак", "netherrack",
				"незерак", "адский камен", "netherrack");
		add(list, "minecraft:terracotta", TargetDomain.STONE, "терракота", "terracotta",
				"терракот", "terracotta");
		add(list, "minecraft:snow_block", TargetDomain.STONE, "снег", "snow",
				"снег", "снеж", "snow");
		add(list, "minecraft:ice", TargetDomain.STONE, "лёд", "ice",
				"лед", "льда", "льду", "ice");

		// === FOOD & CROPS (14) ===
		add(list, "food", TargetDomain.FOOD, "еда", "food",
				"еду", "еды", "еда", "поесть", "покушать", "провиз", "пищ", "перекус", "food", "rations", "meal", "snacks");
		add(list, "minecraft:bread", TargetDomain.FOOD, "хлеб", "bread",
				"хлеб", "bread");
		add(list, "minecraft:cooked_beef", TargetDomain.FOOD, "стейк", "steak",
				"стейк", "говядин", "мяс", "steak", "beef", "meat");
		add(list, "minecraft:cooked_porkchop", TargetDomain.FOOD, "свинина", "porkchop",
				"свинин", "porkchop", "pork");
		add(list, "minecraft:cooked_chicken", TargetDomain.FOOD, "курица", "chicken",
				"куриц", "курятин", "chicken");
		add(list, "minecraft:apple", TargetDomain.FOOD, "яблоки", "apples",
				"яблок", "apple", "apples");
		add(list, "minecraft:carrot", TargetDomain.FOOD, "морковь", "carrots",
				"морков", "carrot", "carrots");
		add(list, "minecraft:potato", TargetDomain.FOOD, "картошка", "potatoes",
				"картош", "картофел", "potato", "potatoes");
		add(list, "minecraft:wheat", TargetDomain.FOOD, "пшеница", "wheat",
				"пшениц", "урожа", "wheat", "crops");
		add(list, "minecraft:sweet_berries", TargetDomain.FOOD, "ягоды", "berries",
				"ягод", "berries", "berry");
		add(list, "minecraft:melon_slice", TargetDomain.FOOD, "арбуз", "melon",
				"арбуз", "melon");
		add(list, "minecraft:pumpkin", TargetDomain.FOOD, "тыква", "pumpkin",
				"тыкв", "pumpkin");
		add(list, "minecraft:cooked_salmon", TargetDomain.FOOD, "рыба", "fish",
				"рыб", "лосос", "треск", "fish", "salmon", "cod");
		add(list, "minecraft:cake", TargetDomain.FOOD, "торт", "cake",
				"торт", "cake");

		// === SURVIVAL ITEMS (16) ===
		add(list, "minecraft:torch", TargetDomain.ITEM, "факелы", "torches",
				"факел", "torch", "torches");
		add(list, "minecraft:arrow", TargetDomain.ITEM, "стрелы", "arrows",
				"стрел", "arrow", "arrows");
		add(list, "minecraft:stick", TargetDomain.ITEM, "палки", "sticks",
				"палк", "палок", "stick", "sticks");
		add(list, "#minecraft:planks", TargetDomain.ITEM, "доски", "planks",
				"доск", "досок", "plank", "planks");
		add(list, "minecraft:bucket", TargetDomain.ITEM, "ведро", "bucket",
				"ведр", "bucket");
		add(list, "minecraft:iron_pickaxe", TargetDomain.ITEM, "кирка", "pickaxe",
				"кирк", "pickaxe", "pick");
		add(list, "minecraft:iron_axe", TargetDomain.ITEM, "топор", "axe",
				"топор", "axe");
		add(list, "minecraft:iron_sword", TargetDomain.ITEM, "меч", "sword",
				"меч", "sword");
		add(list, "minecraft:iron_shovel", TargetDomain.ITEM, "лопата", "shovel",
				"лопат", "shovel");
		add(list, "minecraft:shield", TargetDomain.ITEM, "щит", "shield",
				"щит", "shield");
		add(list, "#minecraft:beds", TargetDomain.ITEM, "кровать", "bed",
				"кроват", "bed");
		add(list, "minecraft:chest", TargetDomain.ITEM, "сундук", "chest",
				"сундук", "chest");
		add(list, "minecraft:crafting_table", TargetDomain.ITEM, "верстак", "crafting table",
				"верстак", "crafting table", "workbench");
		add(list, "minecraft:furnace", TargetDomain.ITEM, "печь", "furnace",
				"печк", "печь", "печи", "furnace");
		add(list, "#minecraft:small_flowers", TargetDomain.ITEM, "цветы", "flowers",
				"цвет", "мак", "одуванчик", "flower", "flowers");
		add(list, "minecraft:iron_ingot", TargetDomain.ITEM, "железный слиток", "iron ingot",
				"железный слиток", "слиток", "слитк", "iron ingot", "ingot");

		// === WAYPOINTS (12) ===
		add(list, "home", TargetDomain.WAYPOINT, "дом", "home",
				"домой", "дома", "дом", "home");
		add(list, "base", TargetDomain.WAYPOINT, "база", "base",
				"базу", "базе", "база", "баз", "base");
		add(list, "mine", TargetDomain.WAYPOINT, "шахта", "mine",
				"шахт", "mine", "quarry");
		add(list, "farm", TargetDomain.WAYPOINT, "ферма", "farm",
				"ферм", "огород", "farm");
		add(list, "portal", TargetDomain.WAYPOINT, "портал", "portal",
				"портал", "portal");
		add(list, "village", TargetDomain.WAYPOINT, "деревня", "village",
				"деревн", "village");
		add(list, "camp", TargetDomain.WAYPOINT, "лагерь", "camp",
				"лагер", "привал", "camp");
		add(list, "forest", TargetDomain.WAYPOINT, "лес", "forest",
				"лес", "рощ", "forest", "woods");
		add(list, "lake", TargetDomain.WAYPOINT, "озеро", "lake",
				"озер", "речк", "берег", "lake", "river");
		add(list, "cave", TargetDomain.WAYPOINT, "пещера", "cave",
				"пещер", "cave");
		add(list, "chest", TargetDomain.WAYPOINT, "склад", "storage",
				"склад", "хранилищ", "storage");
		add(list, "bed", TargetDomain.WAYPOINT, "спальня", "bed",
				"спальн", "bedroom");

		return List.copyOf(list);
	}

	private static void add(
			List<TargetEntry> list,
			String canonicalId,
			TargetDomain domain,
			String displayRu,
			String displayEn,
			String... aliases) {
		list.add(new TargetEntry(canonicalId, domain, displayRu, displayEn, List.of(aliases)));
	}
}
