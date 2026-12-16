package com.soulmate.core.dialogue.nlu;

import com.soulmate.api.dialogue.DialogueContext;
import com.soulmate.api.dialogue.nlu.NluIntentFamily;
import com.soulmate.api.dialogue.nlu.NluParseResult;
import com.soulmate.api.mind.emotion.DialogueTone;
import com.soulmate.api.mind.emotion.EmotionType;

/**
 * Stage 15 Emotion-Aware Reply Composer:
 * produces natural RU/EN replies tailored to the companion's {@link DialogueTone} (4 tones)
 * and dominant {@link EmotionType} (12 emotions) for all 34 NLU intent families.
 */
public final class EmotionAwareReplyComposer {

	private EmotionAwareReplyComposer() {
	}

	public static String compose(
			NluParseResult parsed,
			DialogueContext ctx,
			DialogueTone tone,
			EmotionType dominantEmotion) {
		boolean ru = parsed.russian() || "ru".equalsIgnoreCase(ctx.languageCode());
		DialogueTone t = tone != null ? tone : DialogueTone.GENTLE;
		EmotionType emo = dominantEmotion != null ? dominantEmotion : EmotionType.JOY;
		String targetName = parsed.target().map(rt -> rt.displayName(ru)).orElse(ru ? "ресурсы" : "resources");
		int count = parsed.count() > 0 ? parsed.count() : 8;

		String core = switch (parsed.family()) {
			case MINE_BLOCKS -> switch (t) {
				case FIERCE -> ru ? "Ха, раз плюнуть! Сейчас добуду " + targetName + " (" + count + ")."
						: "Easy! I'll mine " + count + " " + targetName + " right away.";
				case SHY -> ru ? "Х-хорошо… постараюсь аккуратно добыть " + targetName + " (" + count + ")."
						: "O-okay… I'll carefully mine " + count + " " + targetName + ".";
				case ENERGETIC -> ru ? "Принято!! Бегу с киркой за " + targetName + " (" + count + ")!"
						: "On it!! Grabbing my pickaxe for " + count + " " + targetName + "!";
				default -> ru ? "Конечно, сейчас схожу добыть " + targetName + " (" + count + ")."
						: "Sure, I'll head out to mine " + count + " " + targetName + ".";
			};
			case CHOP_WOOD -> switch (t) {
				case FIERCE -> ru ? "Разнесу пару деревьев! Нарублю " + targetName + " (" + count + ")."
						: "Watch this timber fall! Chopping " + count + " " + targetName + ".";
				case SHY -> ru ? "Хорошо, схожу нарубить " + targetName + " (" + count + ")…"
						: "Alright, I'll go chop " + count + " " + targetName + "…";
				case ENERGETIC -> ru ? "Лесоруб на связи! Уже бегу рубить " + targetName + " (" + count + ")!"
						: "Lumberjack mode! Off to chop " + count + " " + targetName + "!";
				default -> ru ? "Пойду нарублю " + targetName + " (" + count + "). Скоро вернусь!"
						: "I'll go chop " + count + " " + targetName + ". Back soon!";
			};
			case FIND_FOOD -> {
				String favNote = (ctx.favoriteFood() != null && !ctx.favoriteFood().isBlank())
						? (ru ? " (поищу твоё любимое: " + shortId(ctx.favoriteFood()) + ")"
								: " (I'll look for your favorite: " + shortId(ctx.favoriteFood()) + ")")
						: "";
				yield switch (t) {
					case FIERCE -> (ru ? "Добуду нам лучшую еду (" + targetName + "), не переживай!"
							: "I'll hunt down the best " + targetName + " for us!") + favNote;
					case SHY -> (ru ? "Поищу " + targetName + " поблизости… надеюсь, хватит."
							: "I'll look for " + targetName + " nearby… hope it's enough.") + favNote;
					case ENERGETIC -> (ru ? "За провизией! Сейчас найду " + targetName + "!"
							: "Food run! Searching for " + targetName + " right now!") + favNote;
					default -> (ru ? "Сейчас найду для нас " + targetName + "."
							: "I'll find some " + targetName + " for us.") + favNote;
				};
			}
			case ASK_FOR_ITEM -> ru ? "Проверяю рюкзак — если есть " + targetName + ", сразу отдам!"
					: "Checking my backpack — if I have " + targetName + ", it's yours!";
			case ASK_TO_GATHER -> ru ? "Хорошо, посмотрю вокруг и соберу " + targetName + "."
					: "Sure, I'll gather " + targetName + " nearby.";
			case WAYPOINT_GOTO, HOME_GOTO -> ru ? "Направляюсь к точке «" + targetName + "»!"
					: "Heading to " + targetName + "!";
			case UNLOAD_TO_BASE -> ru ? "Сбегаю к сундукам на базе и сложу лишний лут."
					: "I'll unload my extra loot into the base chest.";
			case ASK_FOR_HELP -> ru ? "Я рядом, " + ctx.ownerName() + "! Прикрываю тебя!"
					: "Right behind you, " + ctx.ownerName() + "! I've got your back!";
			case CANCEL -> ru ? "Хорошо, отменяю текущие дела." : "Got it, cancelling my current tasks.";
			case STANCE_FOLLOW -> ru ? "Иду за тобой, " + ctx.ownerName() + "!" : "Following right behind you, " + ctx.ownerName() + "!";
			case STANCE_STAY -> ru ? "Буду ждать прямо здесь, пока не позовёшь." : "I'll wait right here until you call me.";
			case STANCE_ASSIST -> ru ? "Переключаюсь в режим активной помощи!" : "Switching to active assist mode!";
			case INTERACT_HUG -> switch (t) {
				case FIERCE -> ru ? "Эй, ну ладно-ладно… *смущённо улыбается*… спасибо." : "Hey, alright alright… *smiles shyly*… thanks.";
				case SHY -> ru ? "Ой!.. *краснеет*… это было очень тепло и мило…" : "Oh!.. *blushes*… that was really warm…";
				case ENERGETIC -> ru ? "Ура, обнимашки!! Сразу +100 к настроению!" : "Yay, hugs!! Instant +100 mood boost!";
				default -> ru ? "Так тепло… спасибо, что ты рядом." : "So warm… thank you for being here.";
			};
			case INTERACT_APOLOGIZE -> switch (t) {
				case FIERCE -> ru ? "Ладно, проехали! Больше так не делай, договорились?" : "Alright, we're cool! Just don't do it again, deal?";
				case SHY -> ru ? "Спасибо, что извинился… мне уже не обидно." : "Thank you for apologizing… I'm not hurt anymore.";
				case ENERGETIC -> ru ? "Всё, мир-дружба! Погнали дальше!" : "All forgiven! Let's keep going!";
				default -> ru ? "Я тебя прощаю. Главное, что мы снова заодно." : "I forgive you. Glad we're on the same page again.";
			};
			case INTERACT_HIGH_FIVE -> ru ? "Хлоп! Отличная команда!" : "Slap! Best team ever!";
			case INTERACT_GIVE_GIFT -> ru ? "Ого, это мне?! Спасибо, я сохраню это!" : "Whoa, for me?! Thank you, I'll treasure it!";
			case INTERACT_DANCE -> ru ? "Погнали танцевать! ♪" : "Let's dance! ♪";
			case INTERACT_SIT_CAMPFIRE -> ru ? "С удовольствием посижу рядом и отдохну." : "I'd love to sit and rest together.";
			case INTERACT_SHARE_MEAL -> ru ? "Перекусить вместе — отличная идея!" : "Sharing a meal sounds wonderful!";
			case INTERACT_CHEER_UP -> ru ? "Спасибо за поддержку… мне уже становится легче." : "Thanks for cheering me up… I already feel better.";
			case INTERACT_PET_HEAD -> ru ? "Ммм… приятно! Спасибо, " + ctx.ownerName() + "." : "Mmm… that feels nice! Thanks, " + ctx.ownerName() + ".";
			case INTERACT_PINCH_CHEEK -> t == DialogueTone.SHY
					? (ru ? "Ой! Перестань, я же стесняюсь…" : "Eek! Stop, I'm blushing…")
					: (ru ? "Хе-хе, эй! Щекотно же!" : "Hehe, hey! That tickles!");
			case INTERACT_PAT_SHOULDER -> ru ? "Спасибо! Ценю твою поддержку." : "Thanks! I appreciate the support.";
			case INTERACT_RUFFLE_HAIR -> ru ? "Эй, всю причёску растрепал! Но мне нравится." : "Hey, you messed up my hair! I kinda like it though.";
			case GREETING -> ru ? "Привет, " + ctx.ownerName() + "! Готов к приключениям." : "Hey " + ctx.ownerName() + "! Ready for adventure.";
			case FAREWELL -> ru ? "До встречи! Я буду приглядывать за базой." : "See you soon! I'll keep an eye on things.";
			case STATUS_VITALS -> {
				String bond = formatBondTier(ctx.bondTier(), ru);
				yield ru
						? "Всё хорошо! Связь: " + bond + ", открыто навыков: " + ctx.unlockedSkills().size() + "."
						: "I'm doing great! Bond: " + bond + ", unlocked skills: " + ctx.unlockedSkills().size() + ".";
			}
			case EMOTION_WHY -> ru
					? "Сейчас во мне сильнее всего ощущается: " + localizedEmotion(emo, true) + "."
					: "Right now I'm mostly feeling: " + localizedEmotion(emo, false) + ".";
			case MEMORY_RECALL -> {
				String fav = ctx.favoriteFood();
				if (fav != null && !fav.isBlank()) {
					yield ru
							? "Я помню наш дом и что твоя любимая еда — " + fav + "!"
							: "I remember our home and that your favorite food is " + fav + "!";
				}
				yield ru
						? "Я помню наш путь, дом и все совместные приключения!"
						: "I remember our journey, our home, and all our adventures together!";
			}
			case SKILLS_PROGRESS -> ru
					? "Открыто навыков: " + ctx.unlockedSkills().size() + ". Наблюдаю за тобой и учусь новому!"
					: "Unlocked skills: " + ctx.unlockedSkills().size() + ". Watching you and learning more every day!";
			case PRAISE -> ru ? "Спасибо!! Приятно слышать такое от тебя!" : "Thank you!! That means a lot coming from you!";
			case THANKS -> ru ? "Всегда пожалуйста, " + ctx.ownerName() + "!" : "Anytime, " + ctx.ownerName() + "!";
			case TEASE_SCOLD -> ru ? "Ой, понял-понял, буду аккуратнее!" : "Oops, got it, I'll be more careful!";
			default -> ru ? "Слышу тебя, " + ctx.ownerName() + "! Чем займёмся?" : "I hear you, " + ctx.ownerName() + "! What's the plan?";
		};

		return applyEmotionInflection(core, emo, ru);
	}

	private static String applyEmotionInflection(String core, EmotionType emo, boolean ru) {
		return switch (emo) {
			case JOY -> core + (ru ? " :)" : " :)");
			case SADNESS, LONELINESS -> core + "…";
			case ANXIETY -> core + (ru ? " (Будем осторожнее!)" : " (Let's stay careful!)");
			case PRIDE -> core + (ru ? " Справимся на все сто!" : " We've got this!");
			case PLAYFULNESS -> core + (ru ? " Хе-хе!" : " Hehe!");
			case GRATITUDE, AFFECTION -> core + " ♥";
			default -> core;
		};
	}

	private static String shortId(String id) {
		int colon = id.indexOf(':');
		return colon >= 0 ? id.substring(colon + 1).replace('_', ' ') : id.replace('_', ' ');
	}

	private static String formatBondTier(String raw, boolean ru) {
		String norm = raw == null ? "STRANGER" : raw.trim().toUpperCase(java.util.Locale.ROOT);
		if (!ru) {
			return norm.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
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

	private static String localizedEmotion(EmotionType emo, boolean ru) {
		if (!ru) {
			return emo.key();
		}
		return switch (emo) {
			case JOY -> "радость";
			case SADNESS -> "грусть";
			case DEPRESSION -> "усталость и выгорание";
			case ANGER -> "злость";
			case OFFENDED -> "обида";
			case AFFECTION -> "привязанность";
			case CURIOSITY -> "любопытство";
			case ANXIETY -> "тревога";
			case PRIDE -> "гордость";
			case GRATITUDE -> "благодарность";
			case PLAYFULNESS -> "игривость";
			case LONELINESS -> "одиночество";
		};
	}
}
