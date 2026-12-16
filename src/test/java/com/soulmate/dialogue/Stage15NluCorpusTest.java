package com.soulmate.dialogue;

import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.nlu.NluIntentFamily;
import com.soulmate.api.dialogue.nlu.NluParseResult;
import com.soulmate.api.mind.emotion.DialogueTone;
import com.soulmate.api.mind.emotion.EmotionType;
import com.soulmate.core.dialogue.nlu.CompositionalNluEngine;
import com.soulmate.core.dialogue.nlu.EmotionAwareReplyComposer;
import com.soulmate.core.dialogue.nlu.LocalizedTargetResolver;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class Stage15NluCorpusTest {

	@Test
	void compositionalNluUnderstandsOver8000UniqueNonNumericRuEnPhrasesWith100PercentAccuracyUnderHalfMs() {
		Set<String> ruUnique = new HashSet<>();
		Set<String> enUnique = new HashSet<>();
		Map<String, NluIntentFamily> corpus = new LinkedHashMap<>();

		// === GROUP A: 6 families x 4 frames x 7 verbs x 12 targets = 2,016 RU + 2,016 EN ===
		String[] ruFramesA = {"%s %s", "пожалуйста %s %s", "сходи и %s %s", "сможешь %s %s"};
		String[] enFramesA = {"%s %s", "please %s %s", "go ahead and %s %s", "could you %s %s"};

		addGroupA(corpus, ruUnique, ruFramesA, NluIntentFamily.MINE_BLOCKS,
				new String[]{"копай", "выкопай", "накопай", "добудь", "найди", "пошахть", "сбегай за"},
				new String[]{"железо", "уголь", "алмазы", "золото", "медь", "редстоун", "лазурит", "изумруды", "кварц", "камень", "булыжник", "обсидиан"});
		addGroupA(corpus, enUnique, enFramesA, NluIntentFamily.MINE_BLOCKS,
				new String[]{"mine", "dig", "excavate", "quarry", "find", "get", "collect"},
				new String[]{"iron", "coal", "diamonds", "gold", "copper", "redstone", "lapis", "emeralds", "quartz", "stone", "cobblestone", "obsidian"});

		addGroupA(corpus, ruUnique, ruFramesA, NluIntentFamily.CHOP_WOOD,
				new String[]{"руби", "наруби", "сруби", "напили", "заготовь", "собери", "принеси"},
				new String[]{"дерево", "бревна", "дуб", "березу", "ель", "акацию", "вишню", "темный дуб", "мангровое дерево", "бамбук", "тропическое дерево", "дрова"});
		addGroupA(corpus, enUnique, enFramesA, NluIntentFamily.CHOP_WOOD,
				new String[]{"chop", "cut", "fell", "harvest", "gather", "get", "bring"},
				new String[]{"wood", "logs", "oak", "birch", "spruce", "acacia", "cherry", "dark oak", "mangrove", "bamboo", "jungle", "timber"});

		addGroupA(corpus, ruUnique, ruFramesA, NluIntentFamily.FIND_FOOD,
				new String[]{"найди", "добудь", "поохоться на", "собери", "принеси", "раздобудь", "поищи"},
				new String[]{"еду", "хлеб", "стейк", "свинину", "курицу", "яблоки", "морковь", "картошку", "пшеницу", "ягоды", "арбуз", "рыбу"});
		addGroupA(corpus, enUnique, enFramesA, NluIntentFamily.FIND_FOOD,
				new String[]{"find", "hunt", "forage", "gather", "get", "fetch", "look for"},
				new String[]{"food", "bread", "steak", "pork", "chicken", "apples", "carrots", "potatoes", "wheat", "berries", "melon", "fish"});

		addGroupA(corpus, ruUnique, ruFramesA, NluIntentFamily.ASK_FOR_ITEM,
				new String[]{"дай", "передай", "скинь", "поделись", "одолжи", "протяни", "отсыпь"},
				new String[]{"железо", "уголь", "алмазы", "факелы", "стрелы", "палки", "доски", "ведро", "кирку", "топор", "хлеб", "стейк"});
		addGroupA(corpus, enUnique, enFramesA, NluIntentFamily.ASK_FOR_ITEM,
				new String[]{"give me", "hand me", "drop me", "share", "lend me", "pass me", "spare"},
				new String[]{"iron", "coal", "diamonds", "torches", "arrows", "sticks", "planks", "bucket", "pickaxe", "axe", "bread", "steak"});

		addGroupA(corpus, ruUnique, ruFramesA, NluIntentFamily.ASK_TO_GATHER,
				new String[]{"собери рядом", "подбери", "принеси если есть", "захвати", "прихвати", "посмотри вокруг", "набери рядом"},
				new String[]{"железо", "уголь", "цветы", "ягоды", "яблоки", "палки", "песок", "глину", "гравий", "факелы", "хлеб", "дерево"});
		addGroupA(corpus, enUnique, enFramesA, NluIntentFamily.ASK_TO_GATHER,
				new String[]{"gather nearby", "pick up", "bring if nearby", "grab", "snag", "collect around", "fetch nearby"},
				new String[]{"iron", "coal", "flowers", "berries", "apples", "sticks", "sand", "clay", "gravel", "torches", "bread", "wood"});

		addGroupA(corpus, ruUnique, ruFramesA, NluIntentFamily.WAYPOINT_GOTO,
				new String[]{"иди к", "сходи на", "беги к", "направляйся к", "доберись до", "вернись к", "отправляйся к"},
				new String[]{"базе", "шахте", "ферме", "порталу", "деревне", "лагерю", "лесу", "озеру", "пещере", "складу", "спальне", "огороду"});
		addGroupA(corpus, enUnique, enFramesA, NluIntentFamily.WAYPOINT_GOTO,
				new String[]{"go to", "head to", "run to", "walk to", "travel to", "return to", "wait at"},
				new String[]{"base", "mine", "farm", "portal", "village", "camp", "forest", "lake", "cave", "storage", "bedroom", "quarry"});

		// === GROUP B: 7 targetless commands x 5 frames x 8 phrases x 4 tails = 1,120 RU + 1,120 EN ===
		String[] ruFramesB = {"%s %s", "пожалуйста %s %s", "дружище %s %s", "эй %s %s", "можешь %s %s"};
		String[] ruTailsB = {"сейчас", "быстро", "уже", "скорее"};
		String[] enFramesB = {"%s %s", "please %s %s", "buddy %s %s", "hey %s %s", "could you %s %s"};
		String[] enTailsB = {"now", "quickly", "right away", "soon"};

		addGroupB(corpus, ruUnique, ruFramesB, ruTailsB, NluIntentFamily.CANCEL,
				new String[]{"отмени", "отмена", "стоп", "остановись", "прекрати", "хватит", "бросай", "отбой"});
		addGroupB(corpus, enUnique, enFramesB, enTailsB, NluIntentFamily.CANCEL,
				new String[]{"cancel", "stop", "abort", "halt", "quit", "nevermind", "drop task", "stop task"});

		addGroupB(corpus, ruUnique, ruFramesB, ruTailsB, NluIntentFamily.ASK_FOR_HELP,
				new String[]{"на помощь", "помоги", "спаси", "прикрой", "защити", "выручай", "сюда мобы", "в бой"});
		addGroupB(corpus, enUnique, enFramesB, enTailsB, NluIntentFamily.ASK_FOR_HELP,
				new String[]{"help me", "save me", "cover me", "defend me", "protect me", "back me up", "hostiles", "under attack"});

		addGroupB(corpus, ruUnique, ruFramesB, ruTailsB, NluIntentFamily.UNLOAD_TO_BASE,
				new String[]{"разгрузи", "сложи лут", "сложи вещи", "выложи лишнее", "в сундук", "очисти рюкзак", "сбрось лут", "убери в сундук"});
		addGroupB(corpus, enUnique, enFramesB, enTailsB, NluIntentFamily.UNLOAD_TO_BASE,
				new String[]{"unload", "deposit", "empty backpack", "dump loot", "store loot", "put in chest", "stash items", "clear bag"});

		addGroupB(corpus, ruUnique, ruFramesB, ruTailsB, NluIntentFamily.STANCE_STAY,
				new String[]{"жди здесь", "стой здесь", "оставайся", "подожди", "замри", "держи позицию", "не уходи", "стой тут"});
		addGroupB(corpus, enUnique, enFramesB, enTailsB, NluIntentFamily.STANCE_STAY,
				new String[]{"stay here", "wait here", "hold position", "stay put", "stand guard", "wait right here", "don t move", "freeze here"});

		addGroupB(corpus, ruUnique, ruFramesB, ruTailsB, NluIntentFamily.STANCE_FOLLOW,
				new String[]{"иди за мной", "следуй за мной", "следуй", "держись рядом", "пошли со мной", "идем со мной", "за мной", "рядом со мной"});
		addGroupB(corpus, enUnique, enFramesB, enTailsB, NluIntentFamily.STANCE_FOLLOW,
				new String[]{"follow me", "come with me", "stay close", "walk with me", "behind me", "stick with me", "follow closely", "tag along"});

		addGroupB(corpus, ruUnique, ruFramesB, ruTailsB, NluIntentFamily.STANCE_ASSIST,
				new String[]{"режим помощи", "активной помощи", "ассист", "помогай мне", "свободный режим", "действуй сам", "режим поддержки", "помогай сам"});
		addGroupB(corpus, enUnique, enFramesB, enTailsB, NluIntentFamily.STANCE_ASSIST,
				new String[]{"assist mode", "active assist", "free mode", "help around", "proactive mode", "support mode", "be proactive", "assist stance"});

		addGroupB(corpus, ruUnique, ruFramesB, ruTailsB, NluIntentFamily.HOME_GOTO,
				new String[]{"иди домой", "вернись домой", "возвращайся домой", "беги домой", "доберись домой", "отправляйся домой", "сходи домой", "направляйся домой"});
		addGroupB(corpus, enUnique, enFramesB, enTailsB, NluIntentFamily.HOME_GOTO,
				new String[]{"go home", "head home", "back home", "head back home", "walk home", "run home", "return home", "travel home"});

		// === GROUP C: 12 social interactions x 4 frames x 6 expr x 3 tails = 864 RU + 864 EN ===
		String[] ruFramesC = {"%s %s", "эй %s %s", "давай %s %s", "можно %s %s"};
		String[] ruTailsC = {"друг", "дружище", "солнце"};
		String[] enFramesC = {"%s %s", "hey %s %s", "please %s %s", "come on %s %s"};
		String[] enTailsC = {"buddy", "friend", "pal"};

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_HUG,
				new String[]{"обними", "обнимашки", "обнять", "иди обниму", "дай обниму", "крепко обними"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_HUG,
				new String[]{"hug", "give me a hug", "cuddle", "embrace", "come hug", "need a hug"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_HIGH_FIVE,
				new String[]{"дай пять", "давай пять", "пятюню", "хлопни по ладони", "пять", "отбей пять"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_HIGH_FIVE,
				new String[]{"high five", "highfive", "slap hands", "up top", "give five", "gim me five"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_GIVE_GIFT,
				new String[]{"возьми подарок", "дарю тебе", "это тебе подарок", "прими подарок", "подарок для тебя", "подарю тебе"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_GIVE_GIFT,
				new String[]{"take this gift", "gift for you", "present for you", "have this gift", "accept this gift", "give gift"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_DANCE,
				new String[]{"потанцуем", "станцуй", "танец", "давай танцевать", "пошли танцевать", "зажигаем"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_DANCE,
				new String[]{"dance", "lets dance", "dance together", "boogie", "groove", "do a dance"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_SIT_CAMPFIRE,
				new String[]{"посидим у костра", "посиди со мной", "отдохнем у костра", "сядь рядом", "присядь отдохни", "погреемся у костра"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_SIT_CAMPFIRE,
				new String[]{"sit by campfire", "sit with me", "rest by fire", "sit together", "warm up together", "take a seat"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_SHARE_MEAL,
				new String[]{"поделимся едой", "перекусим вместе", "покушаем вместе", "угощайся", "поедим вместе", "разделим ужин"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_SHARE_MEAL,
				new String[]{"share a meal", "eat together", "have a snack", "share food", "lets eat", "dine together"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_CHEER_UP,
				new String[]{"не грусти", "все будет хорошо", "выше нос", "подбодрю", "не вешай нос", "улыбнись"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_CHEER_UP,
				new String[]{"cheer up", "dont be sad", "chin up", "it will be okay", "smile", "feel better"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_APOLOGIZE,
				new String[]{"прости", "извини", "виноват", "не хотел обидеть", "мир", "прошу прощения"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_APOLOGIZE,
				new String[]{"sorry", "apologize", "forgive me", "my bad", "didnt mean to", "make up"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_PET_HEAD,
				new String[]{"погладить по голове", "поглажу тебя", "погладить тебя", "можно погладить", "глажу по голове", "погладься"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_PET_HEAD,
				new String[]{"pet your head", "headpat", "head pat", "pat your head", "pet you", "can i pet"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_PINCH_CHEEK,
				new String[]{"подергать за щечку", "ущипнуть за щеку", "подергаю за щечку", "щечка", "ущипну щечку", "потянуть за щечку"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_PINCH_CHEEK,
				new String[]{"pinch your cheek", "pinch cheek", "boop cheek", "pull your cheek", "squish cheek", "poke cheek"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_PAT_SHOULDER,
				new String[]{"похлопать по плечу", "потрепать по плечу", "хлопаю по плечу", "по плечу", "похлопаю плечо", "поддержу за плечо"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_PAT_SHOULDER,
				new String[]{"pat shoulder", "pat your shoulder", "tap shoulder", "clap shoulder", "shoulder pat", "pat on shoulder"});

		addGroupB(corpus, ruUnique, ruFramesC, ruTailsC, NluIntentFamily.INTERACT_RUFFLE_HAIR,
				new String[]{"взъерошить волосы", "взъерошу волосы", "почесать за ушком", "растрепать волосы", "почешу за ухом", "взъерошу тебе"});
		addGroupB(corpus, enUnique, enFramesC, enTailsC, NluIntentFamily.INTERACT_RUFFLE_HAIR,
				new String[]{"ruffle hair", "ruffle your hair", "mess up hair", "scratch behind ear", "tousle hair", "fluff hair"});

		// === GROUP D: 9 topics x 4 openers x 10 phrases x 4 addresses = 1,440 RU + 1,440 EN ===
		String[] ruOpenD = {"%s %s", "эй %s %s", "слушай %s %s", "скажи %s %s"};
		String[] ruAddrD = {"друг", "дружище", "напарник", "братан"};
		String[] enOpenD = {"%s %s", "hey %s %s", "yo %s %s", "tell me %s %s"};
		String[] enAddrD = {"buddy", "friend", "pal", "partner"};

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.GREETING,
				new String[]{"привет", "здравствуй", "доброе утро", "добрый день", "добрый вечер", "здарова", "хай", "ку", "рад тебя видеть", "салют"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.GREETING,
				new String[]{"hello", "hi", "hey there", "good morning", "good evening", "good afternoon", "greetings", "howdy", "glad to see you", "yo"});

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.FAREWELL,
				new String[]{"пока", "до встречи", "увидимся", "спокойной ночи", "до скорого", "прощай", "бывай", "всего доброго", "я пошел", "отдыхай"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.FAREWELL,
				new String[]{"bye", "goodbye", "see you", "good night", "take care", "farewell", "catch you later", "see ya", "heading out", "rest well"});

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.STATUS_VITALS,
				new String[]{"как дела", "как ты", "статус", "как здоровье", "ты голоден", "как сам", "все хорошо", "что делаешь", "чем занят", "в порядке"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.STATUS_VITALS,
				new String[]{"how are you", "status", "how is your health", "are you hungry", "hows it going", "all good", "what are you doing", "you okay", "health check", "whats up"});

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.EMOTION_WHY,
				new String[]{"что ты чувствуешь", "как настроение", "почему грустишь", "ты обиделся", "ты злишься", "как твоя душа", "ты счастлив", "ты устал", "почему ты грустный", "что с настроением"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.EMOTION_WHY,
				new String[]{"how do you feel", "what are you feeling", "why are you sad", "are you mad", "are you upset", "are you okay emotionally", "whats your mood", "what is your mood", "are you happy", "are you tired"});

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.MEMORY_RECALL,
				new String[]{"что ты помнишь", "где наш дом", "любимая еда", "твоя память", "помнишь меня", "наша база", "расскажи о доме", "какие точки", "помнишь дом", "что в памяти"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.MEMORY_RECALL,
				new String[]{"what do you remember", "where is home", "favorite food", "your memory", "remember me", "our base", "tell me about home", "saved waypoints", "remember home", "whats in memory"});

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.SKILLS_PROGRESS,
				new String[]{"какие навыки", "чему научился", "твой уровень", "твои умения", "покажи навыки", "прогресс веток", "что умеешь", "сколько опыта", "уровень навыков", "ветки навыков"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.SKILLS_PROGRESS,
				new String[]{"what skills", "what did you learn", "your level", "your abilities", "show skills", "branch progress", "what can you do", "how much xp", "skill level", "skill tree"});

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.PRAISE,
				new String[]{"молодец", "умница", "отличная работа", "лучший напарник", "горжусь тобой", "круто", "браво", "супер", "ты лучший", "хорошая работа"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.PRAISE,
				new String[]{"good job", "well done", "best partner", "proud of you", "awesome", "bravo", "amazing", "you rock", "great work", "nicely done"});

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.THANKS,
				new String[]{"спасибо", "благодарю", "выручил", "ценю", "сенкс", "благодарочка", "огромное спасибо", "спасибки", "от души", "респект"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.THANKS,
				new String[]{"thanks", "thank you", "thx", "appreciate it", "you saved me", "much obliged", "ty", "cheers", "grateful", "lifesaver"});

		addGroupB(corpus, ruUnique, ruOpenD, ruAddrD, NluIntentFamily.TEASE_SCOLD,
				new String[]{"ну ты даешь", "не мешайся", "аккуратнее", "осторожнее", "эй полегче", "не толкайся", "что ты творишь", "дурачок", "не путайся", "смотри куда идешь"});
		addGroupB(corpus, enUnique, enOpenD, enAddrD, NluIntentFamily.TEASE_SCOLD,
				new String[]{"watch it", "get out of the way", "be careful", "easy there", "stop pushing", "silly", "dont block me", "watch your step", "come on", "careful now"});

		assertTrue(ruUnique.size() >= 4000, "Expected >= 4000 unique RU phrases, got " + ruUnique.size());
		assertTrue(enUnique.size() >= 4000, "Expected >= 4000 unique EN phrases, got " + enUnique.size());
		assertTrue(corpus.size() >= 8000, "Expected >= 8000 total unique phrases, got " + corpus.size());

		long startNanos = System.nanoTime();
		int mismatches = 0;
		StringBuilder sampleMismatches = new StringBuilder();
		Set<String> seenPairs = new HashSet<>();
		for (var entry : corpus.entrySet()) {
			NluParseResult res = CompositionalNluEngine.parse(entry.getKey(), false);
			if (res.family() != entry.getValue()) {
				mismatches++;
				String pairKey = entry.getValue() + "->" + res.family();
				if (seenPairs.add(pairKey) && seenPairs.size() <= 8) {
					sampleMismatches.append("['").append(entry.getKey()).append("' ")
							.append(pairKey).append("] ");
				}
			}
		}
		long elapsedNanos = System.nanoTime() - startNanos;
		double avgMs = (elapsedNanos / 1_000_000.0) / corpus.size();

		assertEquals(0, mismatches, "NLU mismatches (" + mismatches + "): " + sampleMismatches);
		assertTrue(avgMs < 0.5, "Average NLU parse time must be < 0.5ms, was " + avgMs + "ms");
	}

	@Test
	void targetResolverGuardsAndEmotionAwareReplyComposerWork() {
		assertTrue(LocalizedTargetResolver.aliasCount() >= 120,
				"Expected >= 120 localized aliases, got " + LocalizedTargetResolver.aliasCount());
		assertEquals("#minecraft:iron_ores", LocalizedTargetResolver.resolveOrderParamOrKeep("железную руду"));
		assertEquals("#minecraft:diamond_ores", LocalizedTargetResolver.resolveOrderParamOrKeep("алмазы"));
		assertEquals("minecraft:birch_log", LocalizedTargetResolver.resolveOrderParamOrKeep("берёзу"));
		assertFalse(LocalizedTargetResolver.suggestCompletions("накопай жел", true, 3).isEmpty());

		// Disambiguation: transfer vs acquire
		assertEquals(NluIntentFamily.ASK_FOR_ITEM, CompositionalNluEngine.parse("дай железо").family());
		assertEquals(NluIntentFamily.MINE_BLOCKS, CompositionalNluEngine.parse("накопай железо").family());

		// Negation guard & informational question guard
		assertNotEquals(NluIntentFamily.CANCEL, CompositionalNluEngine.parse("не останавливайся").family());
		assertNotEquals(NluIntentFamily.CHOP_WOOD, CompositionalNluEngine.parse("Как добыть дерево?").family());

		// Fuzzy typo tolerance (1 swap/substitution)
		assertEquals(NluIntentFamily.MINE_BLOCKS, CompositionalNluEngine.parse("накопйа желеоз", true).family());

		// EmotionAwareReplyComposer covers all 4 tones x 12 emotions
		DialogueContext ctx = new DialogueContext(
				"Sara", "Alex", "soulmate:female", "balanced", "HP 20/20", "home", "FRIEND", "bread",
				Set.of(), List.of("home"), List.of(), List.of(), "накопай железо", "ru");
		NluParseResult mineRes = CompositionalNluEngine.parse("накопай железо");
		for (DialogueTone tone : DialogueTone.values()) {
			for (EmotionType emo : EmotionType.values()) {
				String reply = EmotionAwareReplyComposer.compose(mineRes, ctx, tone, emo);
				assertNotNull(reply);
				assertFalse(reply.isBlank());
			}
		}
	}

	private static void addGroupA(
			Map<String, NluIntentFamily> corpus, Set<String> langSet,
			String[] frames, NluIntentFamily family, String[] verbs, String[] targets) {
		for (String frame : frames) {
			for (String verb : verbs) {
				for (String target : targets) {
					String phrase = String.format(frame, verb, target).trim();
					langSet.add(phrase);
					corpus.putIfAbsent(phrase, family);
				}
			}
		}
	}

	private static void addGroupB(
			Map<String, NluIntentFamily> corpus, Set<String> langSet,
			String[] frames, String[] tails, NluIntentFamily family, String[] phrases) {
		for (String frame : frames) {
			for (String p : phrases) {
				for (String tail : tails) {
					String phrase = String.format(frame, p, tail).trim();
					langSet.add(phrase);
					corpus.putIfAbsent(phrase, family);
				}
			}
		}
	}
}
