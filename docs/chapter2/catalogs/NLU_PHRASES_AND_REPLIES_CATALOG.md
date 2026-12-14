# Каталог NLU-фраз (10 880+ фраз), локализованных целей и эмоциональных реплик (`docs/chapter2/catalogs/NLU_PHRASES_AND_REPLIES_CATALOG.md`)

> **Цель:** Друг понимает **>= 8 000** уникальных естественных фраз на русском и английском без обращения к внешнему LLM (`< 0.5 мс`, 0 токенов), с проверкой автотестом `Stage15NluCorpusTest`.  
> **Защита от искусственной накрутки:** числовые параметры `[COUNT?]` свёрнуты в 1 вариант при подсчёте корпуса — каждая из **10 880** фраз является реальным лексико-грамматическим высказыванием.

---

## 1. Математика объёма корпуса (10 880 уникальных фраз: 5 440 RU + 5 440 EN)

| Группа | Семейства намерений | Формула комбинаций (на 1 язык) | RU | EN | Итого |
|---|---|---|---:|---:|---:|
| **A. Приказы и просьбы с целью** | `mine_blocks`, `chop_wood`, `find_food`, `ask_for_item`, `ask_to_gather`, `waypoint_goto` (`6`) | `6 × 4 фрейма × 7 глаголов × 12 доменных целей` | `2 016` | `2 016` | **`4 032`** |
| **B. Команды без цели** | `unload_to_base`, `ask_for_help`, `cancel`, `stance_follow`, `stance_stay`, `stance_assist`, `home_goto` (`7`) | `7 × 5 фреймов × 8 глагольных фраз × 4 контекстных хвоста` | `1 120` | `1 120` | **`2 240`** |
| **C. 12 социальных взаимодействий** | `hug`, `high_five`, `give_gift`, `dance_together`, `sit_by_campfire`, `share_meal`, `cheer_up`, `apologize`, `pet_head`, `pinch_cheek`, `pat_shoulder`, `ruffle_hair` (`12`) | `12 × 4 фрейма × 6 выражений × 3 тёплых хвоста` | `864` | `864` | **`1 728`** |
| **D. 9 разговорных и интроспективных тем** | `greeting`, `farewell`, `status_vitals`, `emotion_why`, `memory_recall`, `skills_progress`, `praise`, `tease_scold`, `thanks` (`9`) | `9 × 4 зачина × 10 базовых фраз × 4 обращения` | `1 440` | `1 440` | **`2 880`** |
| **ВСЕГО** | **34 семейства намерений** | Без учёта чисел `[COUNT?]` и опечаток | **`5 440`** | **`5 440`** | **`10 880`** |

---

## 2. 6-уровневый приоритет разрешения неоднозначностей (`CompositionalNluEngine`)

1. **`P1_ABORT_RESCUE`:** `cancel` (*«отмени / стоп / хватит»*, с защитой от отрицания *«не останавливайся»*) и `ask_for_help` (*«спаси / прикрой / на помощь»*) всегда побеждают.
2. **`P2_SOCIAL_HEAL`:** `apologize` (*«прости / извини»*) и явные 12 взаимодействий (если нет глагола добычи/передачи).
3. **`P3_POSTURE_NAV`:** `stance_*` (*«стой / иди за мной / помогай»*) и `waypoint_goto` / `home_goto` (*«иди домой / на точку база»*).
4. **`P4_TRANSFER_VS_ACQUIRE`:**
   - **Глаголы передачи** (*«дай / передай / скинь / поделись»*, *«give / share / drop / hand me»*) → строго `ask_for_item` (из рюкзака: *«дай железо»*).
   - **Глаголы добычи** (*«найди / накопай / добудь / наруби / собери»*, *«find / mine / chop / gather»*) → маршрутизация по домену цели (`#logs` → `chop_wood`, еда/урожай → `find_food`, руда/блок → `mine_blocks`: *«найди железо»* → `#minecraft:iron_ores`, мягкое *«принеси если рядом»* → `ask_to_gather`).
5. **`P5_INTROSPECTION`:** вопросительные маркеры (*«как ты / почему грустишь / что помнишь / какие навыки»*) → `emotion_why` / `status_vitals` / `memory_recall` / `skills_progress`.
6. **`P6_SMALLTALK`:** `greeting` / `praise` / `thanks` / `tease_scold` / `farewell` (если нет совпадения и настроен LLM → передача в `LocalLlmProvider` / `OpenAiCompatProvider`).

---

## 3. Примеры композиционной грамматики по группам

### Группа A — Приказы и просьбы с целью (`4 032` фразы)
- **4 Фрейма (RU):** `[императив]` (*«Накопай железа»*), `[вежливый]` (*«Пожалуйста, накопай железа»*), `[разговорный]` (*«Сходи и накопай железа»*), `[вопрос]` (*«Сможешь накопать железа?»*).
- **4 Фрейма (EN):** `[imperative]` (*"Mine iron"*), `[polite]` (*"Please mine iron"*), `[conversational]` (*"Go ahead and mine iron"*), `[question]` (*"Could you mine iron?"*).
- **Глаголы (7 на семейство):**
  - `mine_blocks`: RU `копай, выкопай, накопай, добудь, найди, пошахть, сбегай за` | EN `mine, dig, excavate, quarry, find, get, collect`
  - `chop_wood`: RU `руби, наруби, сруби, напили, заготовь, собери, принеси` | EN `chop, cut, fell, harvest, gather, get, bring`
  - `find_food`: RU `найди, добудь, поохоться на, собери, принеси, раздобудь, поищи` | EN `find, hunt, forage, gather, get, fetch, look for`
  - `ask_for_item`: RU `дай, передай, скинь, поделись, одолжи, протяни, отсыпь` | EN `give me, hand me, drop me, share, lend me, pass me, spare`
  - `ask_to_gather`: RU `собери рядом, подбери, принеси если есть, захвати, прихвати, посмотри вокруг, набери` | EN `gather nearby, pick up, bring if nearby, grab, snag, collect around, fetch nearby`
  - `waypoint_goto`: RU `иди к, сходи на, беги к, направляйся к, доберись до, жди у, вернись к` | EN `go to, head to, run to, walk to, travel to, wait at, return to`

### Группа B — Команды без цели (`2 240` фраз)
- **Примеры RU:** *«Отмени приказ»*, *«Хватит, остановись сейчас»*, *«Сложи лишний лут в сундук на базе»*, *«Прикрой меня, тут мобы!»*, *«Оставайся ждать здесь»*, *«Иди за мной рядом»*, *«Перейди в режим активной помощи»*, *«Возвращайся домой, уже поздно»*.
- **Примеры EN:** *"Cancel your order"*, *"Stop what you're doing right now"*, *"Unload extra loot into the base chest"*, *"Cover me, hostiles!"*, *"Stay right here and wait"*, *"Follow closely behind me"*, *"Switch to active assist mode"*, *"Head back home, it's getting late"*.

### Группа C — 12 Социальных взаимодействий (`1 728` фраз)
- **Примеры RU:** *«Обними меня, дружище»*, *«Давай пять!»*, *«Возьми подарок от меня»*, *«Пошли потанцуем!»*, *«Давай посидим у костра и отдохнём»*, *«Поделимся едой, перекусим?»*, *«Не грусти, всё будет хорошо»*, *«Прости меня, я не хотел тебя обидеть»*, *«Можно погладить тебя по голове?»*, *«Хе-хе, подёргаю за щёчку»*, *«Молодец, похлопаю по плечу»*, *«Взъерошу тебе волосы»*.
- **Примеры EN:** *"Give me a hug, buddy"*, *"High five!"*, *"Take this gift from me"*, *"Let's dance together!"*, *"Let's sit by the campfire and rest"*, *"Let's share a meal"*, *"Cheer up, everything will be okay"*, *"I'm sorry, I didn't mean to hurt you"*, *"Can I pet your head?"*, *"Hehe, let me pinch your cheek"*, *"Good job, pat on the shoulder"*, *"Let me ruffle your hair"*.

### Группа D — 9 Разговорных и интроспективных тем (`2 880` фраз)
- `greeting` (*«Привет / Доброе утро / Рад тебя видеть»*), `farewell` (*«Пока / До встречи / Увидимся»*), `status_vitals` (*«Как дела / Как здоровье / Ты голоден?»*), `emotion_why` (*«Что ты чувствуешь / Почему грустишь / Ты обиделся?»*), `memory_recall` (*«Что ты помнишь / Где наш дом / Какая моя любимая еда?»*), `skills_progress` (*«Какие у тебя навыки / Чему ты научился?»*), `praise` (*«Ты молодец / Лучший напарник / Горжусь тобой»*), `tease_scold` (*«Ну ты даёшь / Не мешайся / Аккуратнее!»*), `thanks` (*«Спасибо / Благодарю / Выручил!»*).

---

## 4. База локализованных целей (`target_aliases.json` — 120+ алиасов RU/EN)

| Категория | Примеры RU (вкл. падежные основы) | Примеры EN | Резолвится в |
|---|---|---|---|
| **Руды** | `железо, железн* руд*`, `уголь, угл*`, `алмаз*`, `золот*`, `мед*, медн*`, `редстоун, красн* кам*`, `лазурит*`, `изумруд*`, `кварц*`, `обломк*, незерит*` | `iron, iron ore`, `coal`, `diamond*`, `gold*`, `copper*`, `redstone`, `lapis`, `emerald*`, `quartz`, `ancient debris` | `#minecraft:iron_ores`, `#minecraft:coal_ores`, `#minecraft:diamond_ores`, `#minecraft:gold_ores`, `#minecraft:copper_ores`, `#minecraft:redstone_ores`, `#minecraft:lapis_ores`, `#minecraft:emerald_ores`, `minecraft:nether_quartz_ore`, `minecraft:ancient_debris` |
| **Дерево** | `дерев*, бревн*, дров*`, `дуб*`, `берез*`, `ел*, елк*`, `тропическ*`, `акаци*`, `темн* дуб*`, `вишн*, сакур*`, `мангр*`, `бамбук*` | `wood, logs, timber`, `oak`, `birch`, `spruce`, `jungle`, `acacia`, `dark oak`, `cherry`, `mangrove`, `bamboo` | `#minecraft:logs`, `minecraft:oak_log`, `minecraft:birch_log`, `minecraft:spruce_log`, `minecraft:cherry_log`, … |
| **Камень и грунт** | `камен*, булыж*`, `глубинн* сланец`, `песок, песк*`, `грави*`, `глин*`, `земл*, дерн*`, `обсидиан*`, `незерак*`, `терракот*`, `снег*`, `лед, льд*` | `stone, cobble*`, `deepslate`, `sand`, `gravel`, `clay`, `dirt`, `obsidian`, `netherrack`, `terracotta`, `snow`, `ice` | `minecraft:stone`, `minecraft:cobblestone`, `minecraft:deepslate`, `minecraft:sand`, `minecraft:obsidian`, … |
| **Еда и урожай** | `ед*, провиз*`, `хлеб*`, `стейк*, говядин*`, `свинин*`, `куриц*`, `яблок*`, `морков*`, `картош*, картофел*`, `пшениц*`, `ягод*`, `арбуз*`, `тыкв*`, `рыб*, лосос*, треск*` | `food, rations`, `bread`, `steak, beef`, `pork*`, `chicken`, `apple`, `carrot`, `potato`, `wheat`, `berries`, `melon`, `pumpkin`, `fish, salmon, cod` | `food`, `minecraft:bread`, `minecraft:cooked_beef`, `minecraft:apple`, `minecraft:carrot`, `minecraft:wheat`, … |
| **Предметы выживания** | `факел*`, `стрел*`, `палк*`, `доск*`, `ведр*`, `кирк*`, `топор*`, `меч*`, `лопат*`, `щит*`, `кроват*`, `сундук*`, `верстак*`, `печ*`, `цвет*, мак*, одуванчик*` | `torch*`, `arrow*`, `stick*`, `plank*`, `bucket`, `pickaxe`, `axe`, `sword`, `shovel`, `shield`, `bed`, `chest`, `crafting table`, `furnace`, `flower*` | `minecraft:torch`, `minecraft:arrow`, `#minecraft:planks`, `#minecraft:small_flowers`, … |

---

## 5. Матрица эмоционально окрашенных реплик (`EmotionAwareReplyComposer`)

### 5.1 Определение тона из `CharacterAxes`
- **`GENTLE` (Мягкий):** `kindness >= 0`, `sociability >= -0.2`
- **`FIERCE` (Дерзкий / Боевой):** `kindness < 0`, `courage >= 0`
- **`SHY` (Застенчивый):** `sociability < -0.2` или `courage < -0.2`
- **`ENERGETIC` (Энергичный):** `sociability >= 0.3`, `diligence >= 0`

### 5.2 Примеры реплик на одно и то же событие в 4 тонах (RU, с учётом `.male`/`.female`)

| Ситуация | `GENTLE` (Мягкий) | `FIERCE` (Дерзкий) | `SHY` (Застенчивый) | `ENERGETIC` (Энергичный) |
|---|---|---|---|---|
| **Принятие приказа (Шахта)** | «Конечно, сейчас схожу за рудой. Не скучай!» | «Ха, раз плюнуть! Сейчас набью полные карманы.» | «Х-хорошо… постараюсь найти всё аккуратно.» | «Принято!! Уже бегу с киркой наперевес!» |
| **Отказ (`OFFENDED >= 0.65`)** | «Прости, но мне всё ещё обидно… давай сначала помиримся?» | «Сам копай, пока не извинишься!» | «Я… не хочу сейчас… мне правда было обидно…» | «Эй, нет! Сначала извинись, потом поработаем!» |
| **Отказ (`DEPRESSION >= 0.70`)** | «Я совсем без сил… можно просто посидеть немного у костра?» | «Даже я не железный… дай передохнуть, а?» | «Извини… мне сейчас тяжело, нужен маленький перерыв…» | «Уф, батарейка на нуле… подбодри меня или давай отдохнём?» |
| **После объятия (`hug`)** | «Так тепло… спасибо, что ты рядом.» | «Эй, ну ладно-ладно… *смущённо улыбается*… спасибо.» | «Ой!.. *краснеет*… это было очень мило…» | «Ура, обнимашки!! Сразу +100 к настроению!» |
| **После извинения (`apologize`)** | «Я тебя прощаю. Главное, что мы снова заодно.» | «Ладно, проехали! Больше так не делай, договорились?» | «Спасибо, что извинился… мне уже не обидно.» | «Всё, мир-дружба! Погнали дальше!» |

### 5.3 Эмоциональные модификаторы (`EmotionInflection`, 12 эмоций)
Каждый активный ответ дополняется короткой интонационной приставкой/хвостом от доминирующей эмоции (`JOY` → бодрое восклицание, `SADNESS`/`LONELINESS` → тихое многоточие, `ANXIETY` → осторожное напоминание, `PRIDE` → уверенная ремарка, `GRATITUDE`/`AFFECTION` → тёплое обращение, `CURIOSITY` → наблюдательный комментарий, `OFFENDED`/`ANGER` ниже порога отказа → ворчливое согласие).
