# Каталог реакций на окружающую среду — 107 реакций (`docs/chapter2/catalogs/ENVIRONMENT_REACTIONS_CATALOG.md`)

> **Формат ID:** `soulmate:env/<cat>/<slug>`  
> **Датапаки:** `data/soulmate/soulmate/reactions/environment/<pack>.json`  
> **Тиры анти-спама (`ReactionArbiter`):**
> - `T1_CRITICAL` — приор. `90..100`, ruleCD `200t`, catCD `60t` (пробивает глобальный кулдаун мыслей)
> - `T2_EVENT` — приор. `65..85`, ruleCD `1200t`, catCD `180t` (дискретные события)
> - `T3_STATE_EDGE` — приор. `35..60`, ruleCD `2400t`, catCD `300t` (только фронт `false→true` + гистерезис `100t`)
> - `T4_AMBIENT` — приор. `10..30`, ruleCD `4800t`, catCD `600t` (атмосферные реплики)

---

## 1. `weather_sky.json` — Погода и небо (18 реакций)

| # | ID | Триггер | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 1 | `env/weather/rain_start` | Начался дождь под открытым небом | `T3` | `react_shield_eyes` + `SPLASH` + `GREETING` | `SADNESS +0.08`, `ANXIETY +0.05` | «Ой, дождь пошёл… пора искать крышу!» / "Oh, it's raining… let's find shelter!" |
| 2 | `env/weather/rain_stop` | Дождь закончился, небо прояснилось | `T3` | `emo_joy_bounce` + `HAPPY_VILLAGER` + `AGREE` | `JOY +0.12`, `SADNESS -0.10` | «Ура, дождь прошёл! Воздух такой свежий.» / "Rain stopped! The air feels so fresh." |
| 3 | `env/weather/thunder_start` | Началась гроза | `T2` | `emo_anxious_shiver` + `CLOUD` + `DECLINE` | `ANXIETY +0.18` | «Гроза… держись поближе, ладно?» / "Thunderstorm… stay close, okay?" |
| 4 | `env/weather/lightning_close` | Удар молнии `< 24` блоков | `T1` | `react_startle_flinch` + `ELECTRIC_SPARK` + `HURT` | `ANXIETY +0.25` | «Ай! Молния совсем рядом ударила!» / "Whoa! Lightning struck right next to us!" |
| 5 | `env/weather/snow_start` | Пошёл снегопад в холодном биоме | `T3` | `react_smell_flower` + `SNOWFLAKE` + `GREETING` | `JOY +0.10`, `CURIOSITY +0.08` | «Снег идёт! Так красиво кружится…» / "It's snowing! Look how softly it falls…" |
| 6 | `env/weather/freezing_powder_snow` | Друг попал в рыхлый снег | `T1` | `emo_anxious_shiver` + `SNOWFLAKE` + `HURT` | `ANXIETY +0.20` | «Брр, я проваливаюсь в снег!» / "Brr, I'm sinking in powder snow!" |
| 7 | `env/weather/sunrise` | Рассвет (`dayTime` 23000..500) под небом | `T4` | `emo_joy_bounce` + `END_ROD` + `GREETING` | `JOY +0.12`, `ANXIETY -0.10` | «Доброе утро! Какой красивый рассвет.» / "Good morning! What a gorgeous sunrise." |
| 8 | `env/weather/high_noon` | Полдень, ясно, тепло | `T4` | `react_shield_eyes` + `WAX_ON` | `JOY +0.06` | «Солнце в зените — отличный день для дел!» / "Sun's high — great day to get things done!" |
| 9 | `env/weather/sunset` | Закат (`dayTime` 12000..13200) | `T4` | `emo_sad_sigh` + `FLAME` | `AFFECTION +0.08`, `ANXIETY +0.05` | «Закат… скоро стемнеет, может домой?» / "Sunset… it'll be dark soon, head home?" |
| 10 | `env/weather/night_falls` | Наступила ночь вдали от дома | `T3` | `emo_anxious_shiver` + `SMOKE` | `ANXIETY +0.12` | «Уже совсем темно. Смотри по сторонам!» / "It's pitch dark now. Watch our backs!" |
| 11 | `env/weather/full_moon` | Полнолуние (`moonPhase == 0`) ночью | `T4` | `gesture_inspect` + `GLOW` | `CURIOSITY +0.10`, `ANXIETY +0.06` | «Полная луна… сегодня мобов будет больше.» / "Full moon… mobs will be fiercer tonight." |
| 12 | `env/weather/starry_sky` | Ясная ночь, безопасно дома/у костра | `T4` | `emo_joy_bounce` + `END_ROD` | `JOY +0.08`, `AFFECTION +0.10` | «Сколько звёзд сегодня на небе…» / "So many stars in the sky tonight…" |
| 13 | `env/weather/emerge_from_cave` | Выход из пещеры (`skyLight 0→15`) днём | `T2` | `react_shield_eyes` + `HAPPY_VILLAGER` + `AGREE` | `JOY +0.15`, `ANXIETY -0.15` | «Наконец-то солнечный свет!» / "Sunlight at last!" |
| 14 | `env/weather/enter_shelter_rain` | Зашли под крышу во время дождя | `T3` | `react_warm_hands` + `HAPPY_VILLAGER` | `JOY +0.10`, `GRATITUDE +0.08` | «Фух, под крышей сухо и уютно.» / "Phew, dry and cozy under a roof." |
| 15 | `env/weather/long_rain_gloom` | Дождь идёт `> 6000t` без укрытия | `T4` | `emo_sad_sigh` + `DRIPPING_WATER` | `SADNESS +0.12` | «Всё ещё льёт… я промок до нитки.» / "Still pouring… I'm soaked through." |
| 16 | `env/weather/rainbow_after_storm` | Гроза сменилась ясным днём | `T2` | `gesture_celebrate` + `HAPPY_VILLAGER` | `JOY +0.18`, `ANXIETY -0.20` | «Буря позади! Можно выдохнуть.» / "The storm passed! We can breathe easy." |
| 17 | `env/weather/fog_twilight` | Сумерки в лесу или болоте | `T4` | `gesture_inspect` + `MYCELIUM` | `CURIOSITY +0.06`, `ANXIETY +0.06` | «В сумерках тут жутковато, но красиво.» / "Eerie in the twilight, yet kinda pretty." |
| 18 | `env/weather/midnight_yawn` | Полночь (`17500..18500`) без сна | `T4` | `emo_depressed_slump` + `CLOUD` | `SADNESS +0.05` | «*зевок*… уже глубокая ночь, не хочешь поспать?» / "*yawn*… it's midnight, wanna sleep?" |

---

## 2. `biomes_dimensions.json` — Биомы и измерения (22 реакции)

| # | ID | Триггер | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 19 | `env/biome/cherry_grove` | Вход в Вишнёвую рощу | `T3` | `react_smell_flower` + `CHERRY_LEAVES` + `GREETING` | `JOY +0.18`, `AFFECTION +0.12` | «Вау! Лепестки сакуры… давай останемся тут чуть дольше?» / "Whoa! Cherry blossoms… can we stay a bit?" |
| 20 | `env/biome/lush_caves` | Вход в Пышные пещеры | `T3` | `gesture_inspect` + `SPORE_BLOSSOM_AIR` | `CURIOSITY +0.18`, `JOY +0.12` | «Светящиеся ягоды и мох под землёй! Волшебно!» / "Glow berries and moss underground! Magical!" |
| 21 | `env/biome/deep_dark` | Вход в Deep Dark / скалк рядом | `T1` | `emo_anxious_shiver` + `SCULK_SOUL` + `DECLINE` | `ANXIETY +0.30` | «Тссс! Здесь скалк… давай идти на цыпочках!» / "Shhh! Sculk here… let's sneak quietly!" |
| 22 | `env/biome/nether_enter` | Вход в Незер | `T2` | `react_startle_flinch` + `FLAME` + `DECLINE` | `ANXIETY +0.20`, `CURIOSITY +0.10` | «Жарко-то как! Не отходи далеко в Незере.» / "So hot! Don't wander far in the Nether." |
| 23 | `env/biome/crimson_forest` | Вход в Багровый лес | `T3` | `gesture_inspect` + `CRIMSON_SPORE` | `CURIOSITY +0.10`, `ANXIETY +0.08` | «Красный лес из грибов… и хоглины где-то рядом.» / "Red fungus forest… watch out for hoglins." |
| 24 | `env/biome/warped_forest` | Вход в Искажённый лес | `T3` | `gesture_inspect` + `WARPED_SPORE` | `CURIOSITY +0.14` | «Бирюзовый лес — тут спокойнее, только не смотри эндерменам в глаза.» / "Teal forest — calmer here, just don't stare at endermen." |
| 25 | `env/biome/soul_sand_valley` | Вход в Долину песка душ | `T3` | `emo_anxious_shiver` + `SOUL` | `ANXIETY +0.18`, `SADNESS +0.08` | «Жуткое место… земля будто держит за ноги.» / "Creepy place… the sand feels heavy." |
| 26 | `env/biome/basalt_deltas` | Вход в Базальтовые дельты | `T3` | `react_shield_eyes` + `ASH` | `ANXIETY +0.15` | «Пепел в глаза летит! Осторожно, лава под ногами.» / "Ash in my eyes! Careful of magma pockets." |
| 27 | `env/biome/end_enter` | Вход в Край (The End) | `T2` | `react_startle_flinch` + `PORTAL` + `DECLINE` | `ANXIETY +0.25`, `CURIOSITY +0.15` | «Бездна вокруг… держимся вместе до конца!» / "Void all around… we stick together to the end!" |
| 28 | `env/biome/desert` | Вход в Пустыню | `T3` | `react_shield_eyes` + `CLOUD` | `CURIOSITY +0.06` | «Песок, жара и кактусы. Не забудь воду!» / "Sand, heat, and cacti. Stay hydrated!" |
| 29 | `env/biome/snowy_taiga` | Вход в Снежную тайгу | `T3` | `react_warm_hands` + `SNOWFLAKE` | `CURIOSITY +0.08` | «Морозно! Костёр бы сейчас не помешал.» / "Freezing! A campfire would feel great." |
| 30 | `env/biome/jungle` | Вход в Джунгли | `T3` | `gesture_inspect` + `HAPPY_VILLAGER` | `CURIOSITY +0.14`, `PLAYFULNESS +0.08` | «Настоящие джунгли! Может, встретим попугаев или бамбук?» / "Real jungle! Maybe we'll spot parrots or bamboo?" |
| 31 | `env/biome/swamp` | Вход в Болото / Мангры | `T3` | `emo_sad_sigh` + `SLIME` | `ANXIETY +0.06`, `CURIOSITY +0.08` | «Хлюпает под ногами… зато тут бывают слизни и лягушки.» / "Squishy mud… at least there are frogs and slimes." |
| 32 | `env/biome/ocean_beach` | Выход к океану / на пляж | `T3` | `emo_joy_bounce` + `SPLASH` | `JOY +0.12`, `PLAYFULNESS +0.08` | «Море! Шум волн такой приятный.» / "The ocean! The sound of waves is so calming." |
| 33 | `env/biome/mushroom_island` | Вход на Грибной остров | `T2` | `gesture_celebrate` + `MYCELIUM` + `GREETING` | `JOY +0.25`, `CURIOSITY +0.20` | «Грибной остров! Мы нашли одно из самых редких мест!» / "Mushroom island! One of the rarest places ever!" |
| 34 | `env/biome/flower_forest` | Вход в Цветочный лес | `T3` | `react_smell_flower` + `HEART` | `JOY +0.16`, `AFFECTION +0.10` | «Сколько цветов! Хочется собрать букет.» / "So many flowers! Makes me want to pick a bouquet." |
| 35 | `env/biome/mountain_peak` | Высота `Y >= 140` (горная вершина) | `T3` | `emo_proud_pose` + `CLOUD` | `PRIDE +0.14`, `JOY +0.12` | «Ого, какой вид с вершины! Мы выше облаков!» / "Whoa, what a view from the peak! Above the clouds!" |
| 36 | `env/biome/dripstone_cave` | Вход в Карстовую пещеру | `T3` | `gesture_inspect` + `DRIPPING_WATER` | `CURIOSITY +0.10`, `ANXIETY +0.08` | «Острые сталактиты сверху — смотри, чтобы не упали!» / "Sharp stalactites overhead — watch out!" |
| 37 | `env/biome/pale_garden` | Вход в Бледный сад (Pale Garden) | `T3` | `emo_anxious_shiver` + `PALE_OAK_LEAVES` | `ANXIETY +0.20` | «Тихо слишком… этот серый лес меня пугает.» / "Too quiet… this pale forest gives me chills." |
| 38 | `env/biome/badlands` | Вход в Пустоши (Badlands) | `T3` | `gesture_inspect` + `WAX_ON` | `CURIOSITY +0.12` | «Разноцветная терракота и золото близко к поверхности!» / "Colorful terracotta and surface gold!" |
| 39 | `env/biome/savanna` | Вход в Саванну | `T3` | `emo_joy_bounce` + `HAPPY_VILLAGER` | `JOY +0.08` | «Просторы саванны и акации — легко бежать!» / "Wide savanna plains and acacia — great for running!" |
| 40 | `env/biome/overworld_return` | Возврат из Незера/Края в Обычный мир | `T2` | `emo_joy_bounce` + `HAPPY_VILLAGER` + `AGREE` | `JOY +0.18`, `ANXIETY -0.22` | «Дома, в родном мире! Как же хорошо!» / "Back in the Overworld! Feels so good!" |

---

## 3. `blocks_cozy.json` — Уютные блоки и окружение (20 реакций)

| # | ID | Триггер | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 41 | `env/block/campfire_warmth` | Костёр `< 5` блоков (ночь/дождь/холод) | `T3` | `react_warm_hands` + `FLAME` | `JOY +0.12`, `DEPRESSION -0.10`, `SADNESS -0.08` | «Ммм, так тепло у костра…» / "Mmm, so warm by the campfire…" |
| 42 | `env/block/jukebox_playing` | Играющий проигрыватель `< 12` блоков | `T3` | `react_music_bop` + `NOTE` + `GREETING` | `JOY +0.18`, `PLAYFULNESS +0.20` | «О, музыка! Классный ритм!» / "Ooh, music! Awesome beat!" |
| 43 | `env/block/flower_admire` | Цветы `< 3` блоков на прогулке | `T4` | `react_smell_flower` + `HAPPY_VILLAGER` | `JOY +0.08`, `AFFECTION +0.06` | «Какой нежный цветок…» / "Such a pretty flower…" |
| 44 | `env/block/beehive_buzz` | Пчелиный улей/гнездо `< 6` блоков | `T3` | `gesture_inspect` + `DRIPPING_HONEY` | `CURIOSITY +0.10` | «Пчёлы жужжат! Может, там есть мёд?» / "Bees buzzing! Wonder if there's honey?" |
| 45 | `env/block/amethyst_geode` | Аметистовый блок/друза `< 6` блоков | `T3` | `gesture_inspect` + `END_ROD` | `CURIOSITY +0.16`, `JOY +0.10` | «Аметист так красиво звенит!» / "Amethyst chimes so beautifully!" |
| 46 | `env/block/enchanting_table` | Стол зачарований + полки `< 6` блоков | `T3` | `gesture_inspect` + `ENCHANT` | `CURIOSITY +0.14` | «Магические руны летают в воздухе…» / "Magic runes floating in the air…" |
| 47 | `env/block/nether_portal_hum` | Портал в Незер `< 8` блоков | `T3` | `emo_anxious_shiver` + `PORTAL` | `CURIOSITY +0.08`, `ANXIETY +0.10` | «Портал гудит… мы туда собираемся?» / "The portal's humming… are we going in?" |
| 48 | `env/block/cake_spotted` | Торт `< 6` блоков | `T3` | `emo_joy_bounce` + `HEART` + `GREETING` | `JOY +0.15`, `PLAYFULNESS +0.12` | «Торт!! У нас праздник?» / "Cake!! Are we celebrating?" |
| 49 | `env/block/furnace_smelting` | Горящая печь/плавильня `< 5` блоков | `T4` | `react_warm_hands` + `SMOKE` | `GRATITUDE +0.05` | «Печка работает, пахнет уютом и делом.» / "Furnace is going — smells like progress." |
| 50 | `env/block/lantern_glow` | Фонарь рядом в темноте | `T4` | `emo_joy_bounce` + `GLOW` | `ANXIETY -0.08` | «Тёплый свет фонаря — сразу спокойнее.» / "Warm lantern light — feels safer already." |
| 51 | `env/block/waterfall_nearby` | Падающая вода (`>= 4` блоков высоты) `< 8` м | `T4` | `gesture_inspect` + `SPLASH` | `JOY +0.08`, `CURIOSITY +0.08` | «Какой красивый водопад!» / "What a lovely waterfall!" |
| 52 | `env/block/bookshelf_library` | `>= 6` книжных полок рядом | `T4` | `gesture_inspect` + `ENCHANT` | `CURIOSITY +0.12` | «Целая библиотека! Сколько тут историй…» / "A whole library! So many stories…" |
| 53 | `env/block/bell_ring` | Колокол деревни рядом | `T3` | `react_startle_flinch` + `NOTE` | `CURIOSITY +0.08` | «Дзынь! Деревенский колокол.» / "Ding! A village bell." |
| 54 | `env/block/beacon_beam` | Активный маяк `< 20` блоков | `T2` | `emo_proud_pose` + `END_ROD` | `PRIDE +0.18`, `JOY +0.15` | «Маяк сияет в небо! Чувствую прилив сил!» / "Beacon shining skyward! I feel energized!" |
| 55 | `env/block/painting_admire` | Картина на стене дома `< 4` блоков | `T4` | `gesture_inspect` + `HAPPY_VILLAGER` | `JOY +0.06`, `CURIOSITY +0.08` | «Классная картина! Отлично смотрится в доме.» / "Nice painting! Looks great in the house." |
| 56 | `env/block/bed_cozy` | Кровать в доме вечером | `T4` | `emo_sad_sigh` + `CLOUD` | `AFFECTION +0.06` | «Мягкая кровать… хороший был день.» / "Soft bed… it's been a good day." |
| 57 | `env/block/note_block_tone` | Сработал нотный блок `< 8` блоков | `T2` | `react_music_bop` + `NOTE` | `PLAYFULNESS +0.12` | «Хе-хе, забавная нота!» / "Hehe, fun note!" |
| 58 | `env/block/glow_lichen` | Светящийся лишайник/грибосвет в пещере | `T4` | `gesture_inspect` + `GLOW` | `CURIOSITY +0.08`, `ANXIETY -0.05` | «Красиво светится в темноте…» / "Glows so nicely in the dark…" |
| 59 | `env/block/crop_field_ripe` | Рядом спелая грядка пшеницы/моркови | `T3` | `emo_joy_bounce` + `HAPPY_VILLAGER` | `JOY +0.10` | «Урожай поспел! Пора собирать.» / "Crops are ripe! Harvest time." |
| 60 | `env/block/sweet_berries` | Куст сладких ягод `< 5` блоков | `T4` | `react_smell_flower` + `HAPPY_VILLAGER` | `JOY +0.08` | «Сладкие ягоды! Только колючие.» / "Sweet berries! Watch the thorns." |

---

## 4. `wildlife_mobs.json` — Животные и мобы (20 реакций)

| # | ID | Триггер | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 61 | `env/mob/cat_nearby` | Кот/оцелот `< 6` блоков | `T3` | `react_smell_flower` + `HEART` + `GREETING` | `JOY +0.14`, `PLAYFULNESS +0.12` | «Киса!! Какой милый котик!» / "Kitty!! Such a cute cat!" |
| 62 | `env/mob/wolf_friendly` | Приручённый волк `< 6` блоков | `T3` | `emo_joy_bounce` + `HEART` | `JOY +0.12`, `AFFECTION +0.10` | «Хороший пёсик! Надёжный напарник.» / "Good boy! A loyal buddy." |
| 63 | `env/mob/fox_sleeping` | Лиса `< 8` блоков | `T3` | `gesture_inspect` + `HEART` | `CURIOSITY +0.12`, `JOY +0.10` | «Тише, смотри — лисичка!» / "Shh, look — a little fox!" |
| 64 | `env/mob/bee_nearby` | Пчела `< 5` блоков | `T3` | `react_smell_flower` + `HAPPY_VILLAGER` | `JOY +0.08`, `PLAYFULNESS +0.08` | «Пухленькая пчёлка трудится!» / "Chubby little bee hard at work!" |
| 65 | `env/mob/axolotl_nearby` | Аксолотль `< 8` блоков | `T3` | `emo_joy_bounce` + `HEART` | `JOY +0.16`, `PLAYFULNESS +0.12` | «Аксолотль!! Он улыбается!» / "An axolotl!! It's smiling!" |
| 66 | `env/mob/dolphin_nearby` | Дельфин `< 12` блоков | `T3` | `gesture_wave` + `SPLASH` | `JOY +0.15`, `PLAYFULNESS +0.14` | «Дельфин! Поплыли наперегонки?» / "A dolphin! Wanna race?" |
| 67 | `env/mob/parrot_nearby` | Попугай `< 8` блоков | `T3` | `react_music_bop` + `NOTE` | `JOY +0.12`, `PLAYFULNESS +0.12` | «Яркий попугай! Включи музыку, он станцует!» / "Bright parrot! Play music so it dances!" |
| 68 | `env/mob/panda_nearby` | Панда `< 10` блоков | `T3` | `emo_joy_bounce` + `HEART` | `JOY +0.14` | «Панда жуёт бамбук — прямо воплощение спокойствия.» / "A panda munching bamboo — pure chill." |
| 69 | `env/mob/allay_nearby` | Эллей `< 10` блоков | `T3` | `gesture_wave` + `NOTE` | `CURIOSITY +0.15`, `JOY +0.12` | «Эллей! Такой милый маленький помощник!» / "An allay! Such a cute little helper!" |
| 70 | `env/mob/villager_greet` | Житель `< 6` блоков | `T3` | `gesture_wave` + `HAPPY_VILLAGER` | `JOY +0.06` | «Привет, житель! Есть что-нибудь интересное на обмен?» / "Hey villager! Got any good trades?" |
| 71 | `env/mob/iron_golem` | Железный голем `< 10` блоков | `T3` | `emo_proud_pose` + `HAPPY_VILLAGER` | `ANXIETY -0.10`, `CURIOSITY +0.08` | «Вот это великан… с ним в деревне спокойно.» / "What a giant… village feels safe with him." |
| 72 | `env/mob/wandering_trader` | Странствующий торговец `< 10` блоков | `T3` | `gesture_inspect` + `HAPPY_VILLAGER` | `CURIOSITY +0.10` | «Странствующий торговец с ламами! Посмотрим товары?» / "Wandering trader with llamas! Check his wares?" |
| 73 | `env/mob/creeper_spotted` | Крипер `< 12` блоков | `T1` | `react_startle_flinch` + `SMOKE` + `DECLINE` | `ANXIETY +0.25` | «КРИПЕР!! Осторожно, не подпускай его!» / "CREEPER!! Careful, keep it back!" |
| 74 | `env/mob/enderman_spotted` | Эндермен `< 12` блоков | `T3` | `react_shield_eyes` + `PORTAL` | `ANXIETY +0.12`, `CURIOSITY +0.08` | «Эндермен… смотрю строго в пол!» / "Enderman… looking strictly at the floor!" |
| 75 | `env/mob/warden_heartbeat` | Варден `< 24` блоков | `T1` | `emo_anxious_shiver` + `SCULK_SOUL` + `HURT` | `ANXIETY +0.40` | «ВАРДЕН!! Не шуми, уходим немедленно!» / "WARDEN!! Don't make a sound, get out!" |
| 76 | `env/mob/phantom_overhead` | Фантом в небе `< 20` блоков | `T2` | `react_startle_flinch` + `SMOKE` | `ANXIETY +0.15` | «Фантомы сверху! Пора нам выспаться.» / "Phantoms overhead! We really need sleep." |
| 77 | `env/mob/frog_hop` | Лягушка `< 6` блоков | `T4` | `emo_joy_bounce` + `SPLASH` | `PLAYFULNESS +0.10` | «Ква! Забавная лягушка.» / "Ribbit! Funny little frog." |
| 78 | `env/mob/horse_nearby` | Лошадь/осёл `< 8` блоков | `T4` | `gesture_inspect` + `HAPPY_VILLAGER` | `CURIOSITY +0.08` | «Красивая лошадь — с ней путешествовать быстрее!» / "Nice horse — travel would be so fast!" |
| 79 | `env/mob/baby_animal` | Детёныш любого мирного животного `< 6` м | `T3` | `react_smell_flower` + `HEART` | `JOY +0.12`, `AFFECTION +0.08` | «Ой, какой крошечный малыш!» / "Aww, such a tiny baby!" |
| 80 | `env/mob/boss_nearby` | Визер или Эндер-дракон рядом | `T1` | `emo_proud_pose` + `FLAME` + `AGREE` | `ANXIETY +0.20`, `PRIDE +0.15` | «Вот это битва… я с тобой до конца!» / "This is the real fight… I'm with you to the end!" |

---

## 5. `self_vitals_time.json` — Самочувствие и ритм дня (12 реакций)

| # | ID | Триггер | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 81 | `env/self/hungry_rumble` | Сытость `<= 8` без еды в рюкзаке | `T3` | `emo_sad_sigh` + `SMOKE` | `SADNESS +0.08` | «Живот урчит… перекусить бы чем-нибудь.» / "Stomach's rumbling… could use a bite." |
| 82 | `env/self/well_fed` | Сытость восстановилась до `20` | `T3` | `emo_joy_bounce` + `HAPPY_VILLAGER` | `JOY +0.10`, `GRATITUDE +0.06` | «Вкусно! Теперь полно сил.» / "Yum! Full of energy now." |
| 83 | `env/self/low_health_warn` | Здоровье Друга `< 30%` | `T1` | `emo_anxious_shiver` + `DAMAGE_INDICATOR` + `HURT` | `ANXIETY +0.25` | «Мне больно… нужно отступить и подлечиться!» / "I'm hurt bad… need to fall back and heal!" |
| 84 | `env/self/healed_full` | Здоровье восстановилось до `100%` | `T3` | `emo_proud_pose` + `HEART` | `JOY +0.10`, `ANXIETY -0.15` | «Снова в строю!» / "Back to full strength!" |
| 85 | `env/self/bag_nearly_full` | Рюкзак заполнен `>= 23/26` слотов | `T3` | `gesture_shrug` + `SMOKE` | `CURIOSITY +0.04` | «Рюкзак почти битком — пора разгрузиться на базу.» / "Backpack's almost full — time to unload at base." |
| 86 | `env/self/returned_home` | Друг вошёл в зону подтверждённого Дома | `T3` | `emo_joy_bounce` + `HEART` + `GREETING` | `JOY +0.14`, `DEPRESSION -0.12`, `ANXIETY -0.15` | «Дом, милый дом!» / "Home sweet home!" |
| 87 | `env/self/idle_stretch` | Стоит без дела `> 600t` | `T4` | `emo_joy_bounce` | `PLAYFULNESS +0.05` | «*потягивается*… чем займёмся?» / "*stretches*… what's our next move?" |
| 88 | `env/self/lonely_stay` | В `STAY` без игрока `> 3600t` | `T4` | `emo_sad_sigh` + `CLOUD` | `LONELINESS +0.18`, `SADNESS +0.08` | «Как-то тихо тут одному… надеюсь, ты скоро вернёшься.» / "Kinda lonely waiting here… hope you're back soon." |
| 89 | `env/self/burnout_sigh` | `DEPRESSION >= 0.60` | `T4` | `emo_depressed_slump` + `CLOUD` | `SADNESS +0.05` | «Я немного выдохся… можно просто посидеть у костра?» / "I'm feeling worn out… could we just sit by the fire?" |
| 90 | `env/self/new_armor_proud` | Автонадета новая броня тиром выше | `T2` | `emo_proud_pose` + `HAPPY_VILLAGER` + `AGREE` | `PRIDE +0.14`, `GRATITUDE +0.10` | «Ого, новая броня отлично сидит!» / "Whoa, this new armor fits great!" |
| 91 | `env/self/humming_happy` | `JOY >= 0.70`, мирная прогулка | `T4` | `react_music_bop` + `NOTE` | `PLAYFULNESS +0.06` | «♪ ля-ля-ля… отличный день! ♪» / "♪ la-la-la… what a great day! ♪" |
| 92 | `env/self/offended_mutter` | `OFFENDED >= 0.65` | `T4` | `emo_offended_cross_arms` + `ANGRY_VILLAGER` | — | «Хмпф… я всё ещё обижаюсь.» / "Hmph… I'm still upset with you." |

---

## 6. `hazards_discoveries.json` — Опасности и находки (15 реакций)

| # | ID | Триггер | Тир | Клип + Частицы + Голос | Эмоции Δ | Пример мысли (RU / EN) |
|---:|---|---|---|---|---|---|
| 93 | `env/hazard/diamond_ore_spotted` | Алмазная руда `< 8` блоков | `T2` | `gesture_celebrate` + `END_ROD` + `TASK_DONE` | `JOY +0.20`, `CURIOSITY +0.18` | «АЛМАЗЫ!! Смотри прямо там!» / "DIAMONDS!! Look right over there!" |
| 94 | `env/hazard/ancient_debris_spotted` | Древние обломки `< 8` блоков | `T2` | `gesture_celebrate` + `FLAME` + `TASK_DONE` | `JOY +0.22`, `PRIDE +0.15` | «Древние обломки!! Невероятная находка!» / "Ancient debris!! Incredible find!" |
| 95 | `env/hazard/emerald_ore_spotted` | Изумрудная руда `< 8` блоков | `T2` | `gesture_inspect` + `HAPPY_VILLAGER` | `CURIOSITY +0.16`, `JOY +0.12` | «Изумрудная руда — какая редкость!» / "Emerald ore — what a rare find!" |
| 96 | `env/hazard/lava_close` | Лава `< 4` блоков | `T3` | `react_startle_flinch` + `LAVA` | `ANXIETY +0.14` | «Осторожно, лава совсем рядом!» / "Careful, lava right here!" |
| 97 | `env/hazard/deep_ravine` | Обрыв глубиной `>= 12` блоков под краем | `T3` | `react_startle_flinch` + `CLOUD` | `ANXIETY +0.12` | «Ух, какой глубокий обрыв! Не оступись.» / "Whoa, steep drop! Watch your step." |
| 98 | `env/hazard/spawner_spotted` | Спавнер мобов `< 10` блоков | `T2` | `emo_anxious_shiver` + `FLAME` + `DECLINE` | `ANXIETY +0.18`, `CURIOSITY +0.12` | «Спавнер! Ставь факелы быстрее!» / "A mob spawner! Place torches fast!" |
| 99 | `env/hazard/loot_chest_found` | Незнакомый сундук в пещере/структуре `< 8` м | `T2` | `gesture_inspect` + `HAPPY_VILLAGER` | `CURIOSITY +0.16`, `JOY +0.10` | «Смотри, сундук с сокровищами!» / "Look, a treasure chest!" |
| 100 | `env/hazard/village_discovered` | Впервые рядом деревня (колокол + жители) | `T2` | `gesture_wave` + `HAPPY_VILLAGER` + `GREETING` | `JOY +0.16`, `CURIOSITY +0.14` | «О, деревня! Можно поторговать и отдохнуть.» / "Oh, a village! We can trade and rest." |
| 101 | `env/hazard/ruined_portal` | Плачущий обсидиан + незерак в Обычном мире | `T3` | `gesture_inspect` + `PORTAL` | `CURIOSITY +0.14` | «Древние руины портала… интересно, что в сундуке?» / "A ruined portal… wonder what's in the chest?" |
| 102 | `env/hazard/mineshaft_rails` | Рельсы + дубовые подпорки под землёй | `T3` | `gesture_inspect` + `SMOKE` | `CURIOSITY +0.14`, `ANXIETY +0.08` | «Заброшенная шахта! Осторожно, пещерные пауки.» / "Abandoned mineshaft! Watch for cave spiders." |
| 103 | `env/hazard/trial_spawner` | Trial Spawner / медные блоки `< 12` м | `T2` | `emo_proud_pose` + `TRIAL_SPAWNER_DETECTED_PLAYER` | `CURIOSITY +0.16`, `ANXIETY +0.14` | «Зал испытаний! Готов к драке?» / "Trial chamber! Ready for a fight?" |
| 104 | `env/hazard/cobweb_trapped` | Друг запутался в паутине | `T1` | `react_startle_flinch` + `CLOUD` | `ANXIETY +0.12` | «Фу, паутина липкая! Выбираюсь!» / "Ew, sticky cobweb! Getting out!" |
| 105 | `env/hazard/sweet_berry_prick` | Укололся о куст ягод / кактус | `T2` | `react_startle_flinch` + `DAMAGE_INDICATOR` + `HURT` | `ANGER +0.06` | «Ай, колючка!» / "Ow, prickly!" |
| 106 | `env/hazard/deep_underground` | Впервые спустились ниже `Y < 0` (глубинный сланец) | `T3` | `gesture_inspect` + `SMOKE` | `CURIOSITY +0.12`, `ANXIETY +0.08` | «Глубинный сланец… мы очень глубоко, здесь живут алмазы.» / "Deepslate… we're super deep, diamond territory." |
| 107 | `env/hazard/darkness_pitch` | Полная темнота (`light == 0`) без факелов | `T3` | `emo_anxious_shiver` + `SMOKE` | `ANXIETY +0.14` | «Ничего не видно! Поставь факел, пожалуйста.» / "Can't see a thing! Place a torch, please." |
