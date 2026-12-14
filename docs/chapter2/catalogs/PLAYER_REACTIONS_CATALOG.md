# Каталог реакций на действия игрока — 76 реакций (`docs/chapter2/catalogs/PLAYER_REACTIONS_CATALOG.md`)

> **Формат ID:** `soulmate:plr/<cat>/<slug>`  
> **Датапаки:** `data/soulmate/soulmate/reactions/player/<pack>.json`  
> **Источник событий:** `PlayerActionReactionBridge` (Fabric-события + 20 Hz наблюдение за владельцем) → `ReactionArbiter`.

---

## 1. `player_combat.json` — Бой и опасность (14 реакций)

| # | ID | Триггер действия игрока | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 1 | `plr/combat/owner_hurt` | Владелец получил урон | `T1` | `react_startle_flinch` + `DAMAGE_INDICATOR` + `DECLINE` | `ANXIETY +0.16` | «Ты в порядке?! Сейчас прикрою!» / "Are you okay?! I've got your back!" |
| 2 | `plr/combat/owner_low_hp` | У владельца `< 3♥` | `T1` | `emo_anxious_shiver` + `HEART` + `HURT` | `ANXIETY +0.28`, `AFFECTION +0.10` | «Осторожно, у тебя мало здоровья! Отступай, поешь!» / "Careful, low HP! Fall back and eat!" |
| 3 | `plr/combat/owner_kill_mob` | Владелец победил враждебного моба | `T2` | `react_clap_cheer` + `HAPPY_VILLAGER` | `PRIDE +0.08`, `JOY +0.08` | «Отличный удар!» / "Nice takedown!" |
| 4 | `plr/combat/owner_kill_streak` | 3+ врага повержены за 20 сек | `T2` | `gesture_celebrate` + `CRIT` + `TASK_DONE` | `PRIDE +0.16`, `JOY +0.14` | «Вот это серия! Ты просто непобедим!» / "What a streak! You're unstoppable!" |
| 5 | `plr/combat/owner_crit_hit` | Критический удар в прыжке | `T3` | `react_clap_cheer` + `CRIT` | `PRIDE +0.08`, `PLAYFULNESS +0.06` | «Красивый крит!» / "Clean crit!" |
| 6 | `plr/combat/owner_bow_shot` | Точный выстрел из лука/арбалета | `T3` | `react_clap_cheer` + `HAPPY_VILLAGER` | `PRIDE +0.08` | «Метко! Прямо в цель!» / "Bullseye! Great shot!" |
| 7 | `plr/combat/owner_shield_block` | Владелец заблокировал удар щитом | `T2` | `emo_proud_pose` + `CRIT` | `PRIDE +0.06`, `ANXIETY -0.06` | «Вовремя щит поднял!» / "Great shield block!" |
| 8 | `plr/combat/owner_kill_boss` | Владелец победил босса (Дракон/Визер/Варден) | `T1` | `gesture_celebrate` + `FIREWORK` + `TASK_DONE` | `PRIDE +0.35`, `JOY +0.35` | «МЫ ЭТО СДЕЛАЛИ!! Это легенда!» / "WE DID IT!! Absolute legend!" |
| 9 | `plr/combat/owner_hit_companion` | Владелец случайно/намеренно ударил Друга | `T1` | `emo_offended_cross_arms` + `ANGRY_VILLAGER` + `HURT` | `OFFENDED +0.28`, `SADNESS +0.15` | «Ай! За что?! Мне обидно…» / "Ow! Why'd you hit me?! That hurt…" |
| 10 | `plr/combat/owner_died` | Владелец погиб | `T1` | `emo_sad_sigh` + `SMOKE` + `HURT` | `SADNESS +0.35`, `ANXIETY +0.20` | «Нет!! Держись, я подожду тебя здесь…» / "No!! Hang on, I'll wait for you…" |
| 11 | `plr/combat/owner_respawned` | Владелец возродился и снова рядом | `T1` | `gesture_wave` + `HEART` + `GREETING` | `JOY +0.22`, `SADNESS -0.20`, `ANXIETY -0.15` | «Фух, ты вернулся! Я так волновался!» / "Phew, you're back! I was so worried!" |
| 12 | `plr/combat/owner_totem_pop` | У владельца сработал Тотем бессмертия | `T1` | `react_startle_flinch` + `TOTEM_OF_UNDYING` | `ANXIETY +0.15`, `GRATITUDE +0.15` | «Тотем спас! Это было на волоске!» / "Totem saved you! That was so close!" |
| 13 | `plr/combat/owner_saved_companion` | Владелец убил моба, атаковавшего Друга | `T2` | `emo_joy_bounce` + `HEART` + `AGREE` | `GRATITUDE +0.20`, `AFFECTION +0.14` | «Спасибо, что прикрыл меня!» / "Thanks for saving me!" |
| 14 | `plr/combat/owner_brandish_sword` | Владелец достал меч при мобах рядом | `T3` | `emo_proud_pose` | `PRIDE +0.06` | «Готов к бою! Я рядом.» / "Ready to fight! Right beside you." |

---

## 2. `player_work_craft.json` — Добыча, крафт и ремесло (14 реакций)

| # | ID | Триггер действия игрока | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 15 | `plr/work/mined_diamond` | Владелец добыл алмазную руду | `T2` | `gesture_celebrate` + `END_ROD` + `TASK_DONE` | `JOY +0.18`, `PRIDE +0.12` | «Алмазик! Богатеем!» / "Diamond! We're rich!" |
| 16 | `plr/work/mined_iron_gold` | Владелец копает железо/золото | `T3` | `gesture_inspect` + `HAPPY_VILLAGER` | `CURIOSITY +0.08` | «Хорошая жила! Смотрю и запоминаю.» / "Good vein! Watching and learning." |
| 17 | `plr/work/chopped_tree` | Владелец срубил дерево | `T3` | `gesture_inspect` + `HAPPY_VILLAGER` | `CURIOSITY +0.08` | «Ловко рубишь! Скоро помогу с лесом.» / "Clean chops! I'll help with timber soon." |
| 18 | `plr/work/planted_crops` | Владелец посадил семена/ростки | `T3` | `react_smell_flower` + `HAPPY_VILLAGER` | `JOY +0.08`, `CURIOSITY +0.08` | «Огород растёт — уютно!» / "Garden's growing — so cozy!" |
| 19 | `plr/work/harvested_crops` | Владелец собрал спелый урожай | `T3` | `react_clap_cheer` + `HAPPY_VILLAGER` | `JOY +0.08` | «Отличный урожай!» / "Great harvest!" |
| 20 | `plr/work/building_streak` | Владелец поставил 8+ блоков постройки | `T3` | `gesture_inspect` + `HAPPY_VILLAGER` | `CURIOSITY +0.10`, `PRIDE +0.06` | «Классная постройка выходит! Подать блоки?» / "Build's looking awesome! Need blocks?" |
| 21 | `plr/work/crafting_table` | Владелец открыл верстак и крафтит | `T3` | `gesture_inspect` | `CURIOSITY +0.08` | «Что мастеришь?» / "What are you crafting?" |
| 22 | `plr/work/enchanted_item` | Владелец зачаровал предмет | `T2` | `react_clap_cheer` + `ENCHANT` + `AGREE` | `CURIOSITY +0.14`, `JOY +0.10` | «Ух ты, светится магией!» / "Ooh, glowing with magic!" |
| 23 | `plr/work/traded_villager` | Владелец поторговал с жителем | `T3` | `emo_joy_bounce` + `HAPPY_VILLAGER` | `JOY +0.08` | «Выгодная сделка?» / "Good trade?" |
| 24 | `plr/work/caught_fish` | Владелец поймал рыбу удочкой | `T2` | `react_clap_cheer` + `SPLASH` | `JOY +0.12`, `PLAYFULNESS +0.10` | «Клюнуло!! Отличный улов!» / "Got a bite!! Nice catch!" |
| 25 | `plr/work/placed_campfire` | Владелец поставил костёр | `T2` | `react_warm_hands` + `FLAME` | `JOY +0.12`, `GRATITUDE +0.08` | «О, костёр! Сразу теплее стало.» / "Oh, a campfire! Feels warmer already." |
| 26 | `plr/work/placed_bed` | Владелец поставил кровать | `T3` | `emo_joy_bounce` + `HEART` | `JOY +0.10`, `AFFECTION +0.08` | «Обустраиваемся! Тут будет наш уголок?» / "Settling in! Is this our spot?" |
| 27 | `plr/work/placed_torch_dark` | Владелец поставил факел в темноте | `T3` | `emo_joy_bounce` + `FLAME` | `GRATITUDE +0.08`, `ANXIETY -0.10` | «О, светло! Спасибо.» / "Ah, light! Thanks." |
| 28 | `plr/work/tamed_pet` | Владелец приручил волка/кота/попугая | `T2` | `gesture_celebrate` + `HEART` + `GREETING` | `JOY +0.18`, `PLAYFULNESS +0.12` | «У нас новый питомец!! Какая прелесть!» / "We have a new pet!! Adorable!" |

---

## 3. `player_movement_stunts.json` — Движение и трюки (12 реакций)

| # | ID | Триггер действия игрока | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 29 | `plr/move/peace_crouch` | Быстрый двойной присед перед Другом | `T2` | `gesture_double_crouch` + `HEART` + `GREETING` | `PLAYFULNESS +0.16`, `JOY +0.12` | «Присед-присед! Хе-хе, привет!» / "Crouch-crouch! Hehe, hi!" |
| 30 | `plr/move/jump_circle` | Владелец прыгает вокруг Друга (3+ прыжка) | `T3` | `emo_joy_bounce` + `HAPPY_VILLAGER` | `PLAYFULNESS +0.14`, `JOY +0.10` | «Энергии хоть отбавляй! Пойдём куда-нибудь?» / "Full of energy! Heading somewhere?" |
| 31 | `plr/move/mlg_water_clutch` | Падение `> 10` блоков спасено водой/лодкой | `T1` | `gesture_celebrate` + `SPLASH` + `TASK_DONE` | `PRIDE +0.20`, `JOY +0.18` | «ВАУ!! Вот это MLG-клатч!!» / "WHOA!! What an MLG clutch!!" |
| 32 | `plr/move/big_fall_hurt` | Владелец упал и получил урон от падения | `T2` | `react_startle_flinch` + `CLOUD` | `ANXIETY +0.12` | «Ой! Сильно ударился? Осторожнее с краями!» / "Ouch! Hard landing? Watch those ledges!" |
| 33 | `plr/move/elytra_takeoff` | Владелец взлетел на элитрах | `T2` | `gesture_wave` + `CLOUD` | `CURIOSITY +0.12`, `JOY +0.10` | «Полетел! Подожди меня, я догоню!» / "Takeoff! Wait up, I'll catch up!" |
| 34 | `plr/move/boat_board` | Владелец сел в лодку рядом | `T3` | `emo_joy_bounce` + `SPLASH` | `JOY +0.10`, `PLAYFULNESS +0.08` | «Поплыли! Место для меня есть?» / "Setting sail! Got room for me?" |
| 35 | `plr/move/horse_mount` | Владелец оседлал лошадь | `T3` | `gesture_wave` | `CURIOSITY +0.08` | «Хорош на коне! Побегу следом!» / "Looking sharp on horseback! I'll jog behind!" |
| 36 | `plr/move/swimming_dive` | Владелец нырнул под воду | `T3` | `emo_joy_bounce` + `BUBBLE` | `PLAYFULNESS +0.08`, `CURIOSITY +0.08` | «Буль-буль! Что там на дне?» / "Glub-glub! Anything down there?" |
| 37 | `plr/move/sprint_far` | Владелец долго спринтует вперёд | `T4` | `emo_joy_bounce` | `PLAYFULNESS +0.06` | «Быстрый ты! Не отстаю!» / "You're fast! Keeping up!" |
| 38 | `plr/move/spin_around` | Владелец покрутился на месте 360°+ | `T3` | `emo_joy_bounce` + `NOTE` | `PLAYFULNESS +0.12` | «Голова не закружилась? Ха-ха!» / "Aren't you dizzy? Haha!" |
| 39 | `plr/move/ladder_climb` | Владелец лезет по высокой лестнице | `T4` | `gesture_inspect` | `CURIOSITY +0.05` | «Лезем наверх! Осторожно.» / "Climbing up! Careful." |
| 40 | `plr/move/sneak_approach` | Владелец тихо подкрадывается к Другу | `T3` | `react_startle_flinch` + `HAPPY_VILLAGER` | `PLAYFULNESS +0.12` | «Ой! Я тебя видел, хитрец!» / "Whoa! I saw you sneaking, sneaky!" |

---

## 4. `player_social_food.json` — Общение, еда и внимание (14 реакций)

| # | ID | Триггер действия игрока | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 41 | `plr/social/eye_contact_stare` | Владелец смотрит прямо в глаза `> 4` сек | `T3` | `tactile_cheek_blush` + `HEART` | `AFFECTION +0.10`, `PLAYFULNESS +0.08` | «Чего так смотришь? У меня что-то на лице?» / "Why are you staring? Something on my face?" |
| 42 | `plr/social/holding_flower` | Владелец держит цветок перед Другом | `T3` | `react_smell_flower` + `HEART` | `AFFECTION +0.12`, `JOY +0.10` | «Ой, какой красивый цветок! Это мне?» / "Ooh, pretty flower! Is that for me?" |
| 43 | `plr/social/holding_cake` | Владелец держит торт/печенье перед Другом | `T3` | `emo_joy_bounce` + `HAPPY_VILLAGER` | `JOY +0.12`, `PLAYFULNESS +0.08` | «Вкусняшка! Поделишься кусочком?» / "Yummy! Gonna share a slice?" |
| 44 | `plr/social/owner_eating` | Владелец ест рядом | `T4` | `gesture_inspect` | `CURIOSITY +0.05` | «Приятного аппетита!» / "Bon appétit!" |
| 45 | `plr/social/gave_food_gift` | Владелец передал/бросил еду Другу | `T2` | `cutscene_receive_gift` + `HEART` + `AGREE` | `GRATITUDE +0.18`, `JOY +0.14` | «Спасибо за еду! Ты лучший!» / "Thanks for the food! You're the best!" |
| 46 | `plr/social/gave_tool_gift` | Владелец передал инструмент/оружие | `T2` | `cutscene_receive_gift` + `HAPPY_VILLAGER` + `AGREE` | `GRATITUDE +0.18`, `PRIDE +0.12` | «Вау, отличный инструмент! Буду беречь.» / "Whoa, awesome tool! I'll take good care of it." |
| 47 | `plr/social/gave_personal_gift` | Предмет отмечен как личный подарок (`soulmate_gift`) | `T2` | `cutscene_receive_gift` + `HEART` + `TASK_DONE` | `AFFECTION +0.25`, `GRATITUDE +0.20`, `OFFENDED -0.25` | «Личный подарок?! Я сохраню его навсегда!» / "A personal gift?! I'll treasure it forever!" |
| 48 | `plr/social/removed_personal_gift` | Владелец забрал назад личный подарок | `T2` | `emo_sad_sigh` + `SMOKE` + `DECLINE` | `OFFENDED +0.20`, `SADNESS +0.18` | «Эй… это же был мой подарок…» / "Hey… I thought that was my gift…" |
| 49 | `plr/social/owner_afk_start` | Владелец AFK `> 1200t` (60 сек) | `T3` | `gesture_poke_afk` + `CLOUD` | `LONELINESS +0.10`, `CURIOSITY +0.08` | «Эй, ты тут? *тык-тык*» / "Hey, you there? *poke-poke*" |
| 50 | `plr/social/owner_afk_return` | Владелец вернулся из AFK | `T2` | `gesture_wave` + `HAPPY_VILLAGER` + `GREETING` | `JOY +0.14`, `LONELINESS -0.15` | «С возвращением! Я уже скучать начал.» / "Welcome back! I was starting to miss you." |
| 51 | `plr/social/played_music_disc` | Владелец вставил пластинку в проигрыватель | `T2` | `react_music_bop` + `NOTE` + `GREETING` | `JOY +0.18`, `PLAYFULNESS +0.18` | «Отличный трек! Потанцуем?» / "Great track! Wanna dance?" |
| 52 | `plr/social/healed_companion` | Владелец вылечил Друга зельем/едой | `T2` | `emo_joy_bounce` + `HEART` + `AGREE` | `GRATITUDE +0.22`, `AFFECTION +0.14` | «Спасибо, сразу легче стало!» / "Thanks, I feel so much better!" |
| 53 | `plr/social/opened_chat_greet` | Владелец давно не писал и написал в чат | `T3` | `gesture_wave` + `HAPPY_VILLAGER` | `JOY +0.10`, `LONELINESS -0.12` | «Рад поболтать с тобой!» / "Happy to chat with you!" |
| 54 | `plr/social/named_companion_changed` | Владелец сменил имя/внешность Друга | `T2` | `emo_proud_pose` + `HAPPY_VILLAGER` + `GREETING` | `JOY +0.14`, `CURIOSITY +0.10` | «Новый образ! Мне идёт?» / "Fresh new look! Does it suit me?" |

---

## 5. `player_state_gear.json` — Состояние и экипировка игрока (10 реакций)

| # | ID | Триггер действия игрока | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 55 | `plr/state/owner_on_fire` | Владелец горит | `T1` | `react_startle_flinch` + `FLAME` + `DECLINE` | `ANXIETY +0.22` | «Ты горишь! Быстрее в воду!» / "You're on fire! Get to water!" |
| 56 | `plr/state/owner_drowning` | Владелец задыхается под водой | `T1` | `react_startle_flinch` + `BUBBLE` | `ANXIETY +0.22` | «Всплывай! Воздух заканчивается!» / "Surface! You're running out of air!" |
| 57 | `plr/state/owner_poisoned` | Владелец отравлен / Иссушение | `T2` | `emo_anxious_shiver` + `SMOKE` | `ANXIETY +0.16` | «Ой, яд! Молоко бы сейчас…» / "Oh no, poison! Milk would help…" |
| 58 | `plr/state/owner_invisible` | Владелец стал невидимым | `T3` | `gesture_inspect` + `CLOUD` | `CURIOSITY +0.14`, `PLAYFULNESS +0.10` | «Эй, куда ты пропал?! Я слышу шаги!» / "Hey, where'd you go?! I hear footsteps!" |
| 59 | `plr/state/owner_diamond_armor` | Владелец надел алмазную/незеритовую броню | `T2` | `react_clap_cheer` + `END_ROD` | `PRIDE +0.14`, `JOY +0.10` | «Ого, вот это броня! Выглядишь грозно!» / "Whoa, serious armor! Looking mighty!" |
| 60 | `plr/state/owner_sleeping` | Владелец лёг спать в кровать | `T3` | `emo_joy_bounce` + `HEART` | `AFFECTION +0.10`, `ANXIETY -0.10` | «Спокойной ночи! Я покараулю.» / "Good night! I'll keep watch." |
| 61 | `plr/state/owner_woke_up` | Владелец проснулся утром | `T2` | `gesture_wave` + `HAPPY_VILLAGER` + `GREETING` | `JOY +0.14` | «С добрым утром! Готов к приключениям?» / "Good morning! Ready for adventure?" |
| 62 | `plr/state/owner_hungry` | Владелец голодает (часто ест / низкая сытость) | `T3` | `gesture_inspect` | `AFFECTION +0.08` | «Ты проголодался? У меня может быть еда в рюкзаке!» / "Hungry? I might have food in my bag!" |
| 63 | `plr/state/owner_holding_tnt` | Владелец держит TNT в руках | `T2` | `react_startle_flinch` + `SMOKE` | `ANXIETY +0.16`, `PLAYFULNESS +0.08` | «Эээ… ты уверен насчёт этого динамита?!» / "Uhh… you sure about that TNT?!" |
| 64 | `plr/state/owner_shield_up_idle` | Владелец долго держит щит без врагов | `T4` | `gesture_shrug` | `CURIOSITY +0.06` | «Тренируешься? Или там кто-то есть?» / "Practicing? Or is someone out there?" |

---

## 6. `player_coop_milestones.json` — Совместные вехи и кооп (12 реакций)

| # | ID | Триггер | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 65 | `plr/milestone/first_home` | Впервые подтверждён общий Дом | `T1` | `gesture_celebrate` + `HEART` + `TASK_DONE` | `JOY +0.30`, `AFFECTION +0.25`, `PRIDE +0.18` | «У нас теперь есть настоящий дом!!» / "We have a real home now!!" |
| 66 | `plr/milestone/home_relocated` | Переезд в новый Дом | `T2` | `emo_joy_bounce` + `HAPPY_VILLAGER` | `CURIOSITY +0.16`, `JOY +0.14` | «Новый дом! Старый я тоже запомнил на всякий случай.» / "New home! I remembered the old one too, just in case." |
| 67 | `plr/milestone/branch_unlocked` | Освоена новая ветка навыков (`Lv 0→1`) | `T1` | `gesture_celebrate` + `END_ROD` + `TASK_DONE` | `PRIDE +0.25`, `JOY +0.22` | «Кажется, я понял, как ты это делаешь! Теперь помогу!» / "I think I got how you do it! Now I can help!" |
| 68 | `plr/milestone/coop_wood_sync` | Рубят лес вместе одновременно | `T3` | `emo_joy_bounce` + `HAPPY_VILLAGER` | `JOY +0.12`, `AFFECTION +0.10` | «Вдвоём дело спорится в два раза быстрее!» / "Together it goes twice as fast!" |
| 69 | `plr/milestone/coop_mine_sync` | Копают руду вместе в шахте | `T3` | `emo_proud_pose` + `HAPPY_VILLAGER` | `PRIDE +0.10`, `AFFECTION +0.10` | «Отличная команда шахтёров!» / "Best mining team ever!" |
| 70 | `plr/milestone/coop_combat_win` | Совместная победа над группой мобов | `T2` | `cutscene_high_five` + `CRIT` + `TASK_DONE` | `PRIDE +0.18`, `JOY +0.16`, `AFFECTION +0.12` | «Мы их сделали! Дай пять!» / "We beat 'em! High five!" |
| 71 | `plr/milestone/bond_tier_up` | Переход на новый уровень близости | `T1` | `gesture_celebrate` + `HEART` + `TASK_DONE` | `AFFECTION +0.30`, `JOY +0.25` | «Мне так хорошо рядом с тобой… спасибо за всё!» / "I'm so glad to be by your side… thank you!" |
| 72 | `plr/milestone/dimension_together` | Совместный переход в Незер/Край | `T2` | `emo_proud_pose` + `PORTAL` | `AFFECTION +0.12`, `CURIOSITY +0.12` | «В другой мир — только вместе!» / "To another world — only together!" |
| 73 | `plr/milestone/days_survived_7` | Прожито 7 игровых дней вместе | `T2` | `emo_joy_bounce` + `HEART` | `AFFECTION +0.15`, `PRIDE +0.12` | «Уже целая неделя вместе! Сколько всего пережили.» / "A whole week together! Look how far we've come." |
| 74 | `plr/milestone/days_survived_30` | Прожито 30 игровых дней вместе | `T1` | `gesture_celebrate` + `FIREWORK` + `TASK_DONE` | `AFFECTION +0.25`, `PRIDE +0.22`, `JOY +0.22` | «Месяц совместного выживания!! Ты лучший напарник!» / "A whole month of survival together!! Best partner ever!" |
| 75 | `plr/milestone/first_hug` | Первое объятие с владельцем | `T1` | `cutscene_hug` + `HEART` + `GREETING` | `AFFECTION +0.30`, `JOY +0.25`, `LONELINESS -0.30` | «Это… было так тепло. Спасибо.» / "That… felt so warm. Thank you." |
| 76 | `plr/milestone/forgiven_after_offense` | Прощение после `apologize` (`OFFENDED → 0`) | `T1` | `cutscene_apologize` + `HEART` + `AGREE` | `OFFENDED -1.0`, `ANGER -0.6`, `GRATITUDE +0.18` | «Ладно… я больше не злюсь. Мир?» / "Okay… I'm not mad anymore. Friends?" |
