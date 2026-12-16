package com.soulmate.core.dialogue;

import com.soulmate.SoulMateMod;
import com.soulmate.api.dialogue.ActionIntent;
import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.DialogueProvider;
import com.soulmate.api.dialogue.DialogueResponse;
import com.soulmate.api.dialogue.nlu.NluParseResult;
import com.soulmate.api.mind.emotion.DialogueTone;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.core.dialogue.nlu.CompositionalNluEngine;
import com.soulmate.core.dialogue.nlu.EmotionAwareReplyComposer;
import com.soulmate.feature.requests.AskForHelpRequest;
import com.soulmate.feature.requests.AskForItemRequest;
import com.soulmate.feature.tasks.ChopWoodTask;
import com.soulmate.feature.tasks.FindFoodTask;
import com.soulmate.feature.tasks.MineBlocksTask;
import com.soulmate.feature.tasks.UnloadToBaseTask;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Always-available zero-latency offline dialogue provider.
 * Understands natural Russian and English commands/questions, references Memory v3 facts,
 * and emits structured {@link ActionIntent}s routed through {@link IntentBridge}.
 */
public final class OfflineFallbackProvider implements DialogueProvider {
	public static final Identifier ID = SoulMateMod.id("offline_fallback");

	private static final Pattern NUMBER_PATTERN = Pattern.compile("\\b(\\d{1,3})\\b");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int priority() {
		return 100;
	}

	@Override
	public String modeKey() {
		return "offline";
	}

	@Override
	public boolean isAvailable() {
		return true;
	}

	@Override
	public DialogueResponse respond(DialogueContext ctx) {
		String raw = ctx.playerMessage();
		NluParseResult parsed = CompositionalNluEngine.parse(raw);
		if (parsed.isRecognized()) {
			String reply = EmotionAwareReplyComposer.compose(parsed, ctx, DialogueTone.GENTLE, EmotionType.JOY);
			return new DialogueResponse(reply, parsed.actionIntent(), ID.toString());
		}
		String lower = raw.toLowerCase(Locale.ROOT);
		boolean ru = "ru".equalsIgnoreCase(ctx.languageCode()) || containsCyrillic(raw);
		int count = extractCount(lower, -1);

		// 1. Cancel / stop
		if (matchesAny(lower, "отмена", "отмени", "стоп", "хватит", "прекрати", "cancel", "stop")) {
			return new DialogueResponse(
					ru ? "Хорошо, останавливаю текущие дела." : "Got it, cancelling my current tasks.",
					ActionIntent.cancel(),
					ID.toString());
		}

		// 2. Stances (stay / follow / assist)
		if (matchesAny(lower, "стой", "жди", "останься", "подожди", "stay", "wait here", "hold position")) {
			return new DialogueResponse(
					ru ? "Буду ждать здесь, пока не позовёшь." : "I'll stay right here until you call me.",
					ActionIntent.stance("stay"),
					ID.toString());
		}
		if (matchesAny(lower, "за мной", "следуй", "идём", "идем", "пошли", "follow", "come with me")) {
			return new DialogueResponse(
					ru ? "Иду за тобой, " + ctx.ownerName() + "!" : "Right behind you, " + ctx.ownerName() + "!",
					ActionIntent.stance("follow"),
					ID.toString());
		}
		if (matchesAny(lower, "помогай", "режим помощи", "ассист", "assist")) {
			return new DialogueResponse(
					ru ? "Переключаюсь в режим активной помощи!" : "Switching to active assist stance!",
					ActionIntent.stance("assist"),
					ID.toString());
		}

		boolean question = isQuestion(lower);

		// 3. Orders: Chop wood (skip when the player is asking a "how/what/why" question)
		if (!question && matchesAny(lower, "руби", "наруби", "дерев", "дров", "бревн", "брёвн", "chop", "wood", "logs", "trees")) {
			int n = count > 0 ? count : 8;
			Map<String, String> params = Map.of("count", Integer.toString(n));
			return new DialogueResponse(
					ru ? "Принято! Пойду нарублю дерева (" + n + ")." : "On it! I'll chop " + n + " logs.",
					ActionIntent.task(ChopWoodTask.ID, params),
					ID.toString());
		}

		// 4. Orders: Mine blocks
		if (matchesAny(lower, "копай", "выкопай", "накопай", "добудь", "шахт", "руду", "руды", "камен", "желез", "угол", "алмаз", "mine", "dig", "ore", "coal", "iron", "diamond", "stone")) {
			int n = count > 0 ? count : 12;
			Map<String, String> params = new LinkedHashMap<>();
			params.put("count", Integer.toString(n));
			String target = detectMineTarget(lower);
			if (!target.isBlank()) {
				params.put("target", target);
			}
			return new DialogueResponse(
					ru ? "Хорошо, займусь добычей (" + n + ")!" : "Sure thing, I'll mine " + n + " blocks!",
					ActionIntent.task(MineBlocksTask.ID, params),
					ID.toString());
		}

		// 5. Orders: Unload to base
		if (matchesAny(lower, "разгрузи", "сложи", "в сундук", "выложи", "unload", "deposit", "store items")) {
			return new DialogueResponse(
					ru ? "Отнесу лишние вещи на базу в сундук." : "I'll unload my extra items into the base chest.",
					ActionIntent.task(UnloadToBaseTask.ID, Map.of()),
					ID.toString());
		}

		// 6. Orders: Find food
		if (matchesAny(lower, "еду", "еды", "поесть", "провиз", "охот", "find food", "get food", "hunt food", "hungry")) {
			int n = count > 0 ? count : 4;
			String favNote = !ctx.favoriteFood().isBlank()
					? (ru ? " Помню, ты любишь " + shortId(ctx.favoriteFood()) + "." : " I remember you like " + shortId(ctx.favoriteFood()) + ".")
					: "";
			return new DialogueResponse(
					(ru ? "Поищу еды (" + n + ")!" : "I'll look for some food (" + n + ")!") + favNote,
					ActionIntent.task(FindFoodTask.ID, Map.of("count", Integer.toString(n))),
					ID.toString());
		}

		// 7. Requests: Ask for help / cover
		if (matchesAny(lower, "помоги", "спаси", "прикрой", "защити", "ко мне", "help", "cover me", "save me")) {
			return new DialogueResponse(
					ru ? "Спешу на помощь!" : "I'm on my way to help!",
					ActionIntent.request(AskForHelpRequest.ID, Map.of()),
					ID.toString());
		}

		// 8. Requests: Ask for item
		if (matchesAny(lower, "дай", "поделись", "передай", "скинь", "give me", "share", "drop me")) {
			Map<String, String> params = new LinkedHashMap<>();
			String item = detectRequestedItem(lower);
			if (!item.isBlank()) {
				params.put("item", item);
			}
			if (count > 0) {
				params.put("count", Integer.toString(count));
			}
			return new DialogueResponse(
					ru ? "Сейчас проверю рюкзак и поделюсь!" : "Let me check my bag and share what I have!",
					ActionIntent.request(AskForItemRequest.ID, params),
					ID.toString());
		}

		// 9. Waypoint goto
		if (matchesAny(lower, "домой", "на базу", "к дому", "go home", "to base")) {
			String homeTarget = findWaypointMatch(ctx, "home");
			return new DialogueResponse(
					ru ? "Направляюсь к точке «" + homeTarget + "»." : "Heading to waypoint '" + homeTarget + "'.",
					ActionIntent.waypointGoto(homeTarget),
					ID.toString());
		}
		if (matchesAny(lower, "иди к", "на точку", "goto ", "go to ")) {
			for (String wp : ctx.waypoints()) {
				String wpName = wp.contains("|") ? wp.substring(0, wp.indexOf('|')) : wp;
				if (!wpName.isBlank() && lower.contains(wpName.toLowerCase(Locale.ROOT))) {
					return new DialogueResponse(
							ru ? "Иду к точке «" + wpName + "»!" : "Heading to waypoint '" + wpName + "'!",
							ActionIntent.waypointGoto(wpName),
							ID.toString());
				}
			}
		}

		// 10. Memory / status / greeting conversation
		if (matchesAny(lower, "привет", "здаров", "доброе", "добрый", "ку", "hello", "hi ", "hey") || lower.equals("hi")) {
			String reply = ru
					? "Привет, " + ctx.ownerName() + "! Я рядом и готов помогать."
					: "Hey " + ctx.ownerName() + "! I'm right here and ready to help.";
			return DialogueResponse.textOnly(reply, ID.toString());
		}

		if (matchesAny(lower, "как дела", "статус", "что делаешь", "как ты", "status", "how are you", "what are you doing")) {
			String fav = !ctx.favoriteFood().isBlank()
					? (ru ? " Помню твою любимую еду: " + shortId(ctx.favoriteFood()) + "." : " I remember your favorite food: " + shortId(ctx.favoriteFood()) + ".")
					: "";
			String bondDisplay = formatBondTier(ctx.bondTier(), ru);
			String reply = ru
					? "Всё хорошо! Связь: " + bondDisplay + ", открыто навыков: " + ctx.unlockedSkills().size() + "." + fav
					: "Doing well! Bond: " + bondDisplay + ", unlocked skills: " + ctx.unlockedSkills().size() + "." + fav;
			return DialogueResponse.textOnly(reply, ID.toString());
		}

		if (matchesAny(lower, "помнишь", "память", "факт", "memory", "remember")) {
			String mem = !ctx.memorySummary().isBlank()
					? ctx.memorySummary()
					: (ru ? "пока только начинаю запоминать наши приключения." : "I'm just starting to remember our adventures.");
			String reply = ru
					? "Вот что я помню: " + mem
					: "Here's what I remember: " + mem;
			return DialogueResponse.textOnly(reply, ID.toString());
		}

		// Default friendly offline response
		String fallback = ru
				? "Слышу тебя, " + ctx.ownerName() + "! Можешь попросить меня нарубить дерева, накопать руды, найти еду, следовать, ждать или пойти домой."
				: "I hear you, " + ctx.ownerName() + "! You can ask me to chop wood, mine ores, find food, follow, stay, or head home.";
		return DialogueResponse.textOnly(fallback, ID.toString());
	}

	private static boolean matchesAny(String lower, String... keywords) {
		for (String kw : keywords) {
			if (lower.contains(kw)) {
				return true;
			}
		}
		return false;
	}

	private static boolean containsCyrillic(String text) {
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c >= '\u0400' && c <= '\u04FF') {
				return true;
			}
		}
		return false;
	}

	private static int extractCount(String lower, int defaultValue) {
		Matcher m = NUMBER_PATTERN.matcher(lower);
		if (m.find()) {
			try {
				return Integer.parseInt(m.group(1));
			} catch (NumberFormatException ignored) {
				return defaultValue;
			}
		}
		return defaultValue;
	}

	private static String detectMineTarget(String lower) {
		if (lower.contains("алмаз") || lower.contains("diamond")) {
			return "minecraft:diamond_ore";
		}
		if (lower.contains("желез") || lower.contains("iron")) {
			return "minecraft:iron_ore";
		}
		if (lower.contains("угол") || lower.contains("coal")) {
			return "minecraft:coal_ore";
		}
		if (lower.contains("золот") || lower.contains("gold")) {
			return "minecraft:gold_ore";
		}
		if (lower.contains("камен") || lower.contains("булыж") || lower.contains("stone") || lower.contains("cobble")) {
			return "minecraft:stone";
		}
		return "";
	}

	private static String detectRequestedItem(String lower) {
		if (lower.contains("факел") || lower.contains("torch")) {
			return "minecraft:torch";
		}
		if (lower.contains("хлеб") || lower.contains("bread")) {
			return "minecraft:bread";
		}
		if (lower.contains("еду") || lower.contains("еды") || lower.contains("food")) {
			return "food";
		}
		if (lower.contains("дерев") || lower.contains("бревн") || lower.contains("wood") || lower.contains("log")) {
			return "minecraft:oak_log";
		}
		if (lower.contains("камен") || lower.contains("булыж") || lower.contains("cobble")) {
			return "minecraft:cobblestone";
		}
		return "";
	}

	private static String findWaypointMatch(DialogueContext ctx, String fallback) {
		for (String wp : ctx.waypoints()) {
			String name = wp.contains("|") ? wp.substring(0, wp.indexOf('|')) : wp;
			if ("home".equalsIgnoreCase(name) || "дом".equalsIgnoreCase(name) || "база".equalsIgnoreCase(name)) {
				return name;
			}
		}
		return fallback;
	}

	private static boolean isQuestion(String lower) {
		String trimmed = lower.trim();
		return trimmed.endsWith("?")
				|| trimmed.startsWith("как ")
				|| trimmed.startsWith("что ")
				|| trimmed.startsWith("где ")
				|| trimmed.startsWith("почему ")
				|| trimmed.startsWith("зачем ")
				|| trimmed.startsWith("кто ")
				|| trimmed.startsWith("how ")
				|| trimmed.startsWith("what ")
				|| trimmed.startsWith("where ")
				|| trimmed.startsWith("why ");
	}

	private static String shortId(String id) {
		int colon = id.indexOf(':');
		return colon >= 0 ? id.substring(colon + 1).replace('_', ' ') : id;
	}

	private static String formatBondTier(String raw, boolean ru) {
		String norm = raw == null ? "STRANGER" : raw.trim().toUpperCase(Locale.ROOT);
		if (!ru) {
			return norm.toLowerCase(Locale.ROOT).replace('_', ' ');
		}
		return switch (norm) {
			case "STRANGER" -> "Незнакомец";
			case "ACQUAINTANCE" -> "Знакомый";
			case "FRIEND" -> "Друг";
			case "PARTNER" -> "Напарник";
			case "CLOSE_FRIEND" -> "Близкий друг";
			case "BEST_FRIEND" -> "Лучший друг";
			case "SOULMATE" -> "Родственная душа";
			default -> norm;
		};
	}
}
