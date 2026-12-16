# Этап 21: Переработка всех 183 триггеров реакций (`WorldClock` + Rising-Edge) и 48+ анимаций

**Цель этапа:** Сохранить все `183` проработанные фразы реакций (`107` на окружающую среду + `76` на игрока), но **полностью переработать систему триггеров** (убрать баг ложного времени суток, убрать затенение одних триггеров другими, подключить все 100% триггеров через детектор фронта `false -> true` с гистерезисом) и снабдить почти каждую реакцию выразительным JSON-клипом анимации, частицами и связью с `CharacterTraitBus`.

---

## 1. Истинные небесные часы Minecraft 26.3 (`WorldClockHelper`)

Создать `src/main/java/com/soulmate/core/reaction/WorldClockHelper.java`:
- **Важно для Minecraft 26.3 API:** В MC 26.3 у `ServerLevel` нет метода `getDayTime()` — используются:
  - `level.dimensionType().hasFixedTime()` — возвращает `true` в Незере и Энде (небесные триггеры времени суток там **строго запрещены**!).
  - `long rawClock = level.getOverworldClockTime()` — истинные часы мира, корректно реагирующие на `/time set`, `/time add` и пропуск ночи сном.
  - `long timeOfDay = Math.floorMod(rawClock, 24000L)`.
  - `long dayNumber = Math.floorDiv(rawClock, 24000L)`.
  - `int lunarPhase = (int) Math.floorMod(dayNumber, 8L)` (и/или `level.getMoonBrightness(pos) >= 0.99f` для полнолуния).
- Точные непересекающиеся окна суток:
  - `SUNRISE`: `timeOfDay >= 23200L || timeOfDay <= 800L`
  - `MORNING`: `timeOfDay >= 801L && timeOfDay <= 4500L`
  - `NOON`: `timeOfDay >= 5500L && timeOfDay <= 6500L`
  - `SUNSET`: `timeOfDay >= 11800L && timeOfDay <= 13100L`
  - `STARRY_SKY`: `timeOfDay >= 13500L && timeOfDay <= 22500L` (только если `canSeeSky && !isRaining()`)
  - `FULL_MOON`: `STARRY_SKY && lunarPhase == 0`
  - `NEW_MOON`: `STARRY_SKY && lunarPhase == 4`

---

## 2. Многопоточный сбор кандидатов и Rising-Edge гистерезис (`ReactionEdgeTracker`)

### 2.1 Проблема старого кода
В `ContextualReactionService.detectEnvironmentTrigger` использовался один метод с ранними `return`: если шёл дождь или рядом стоял костёр, Друг **никогда** не доходил до проверки биомов, руд, мобов, сундуков или времени суток. Кроме того, отсутствовал трекер перехода `false -> true`, из-за чего реакции на постоянные состояния срабатывали невпопад.

### 2.2 Новая архитектура (`EnvironmentConditionProbes` + `ReactionEdgeTracker`)
- Разбить проверку среды на **6 независимых бюджетных проб** (вызываются раз в `40t` со сдвигом по `entity.getId()`):
  1. **Weather & Sky Probe:** дождь (начало/конец), гроза, снег, рассвет, утро, полдень, закат, звёздное небо, полнолуние, подземная темнота.
  2. **Biome & Dimension Probe:** все биомы из `env_biomes.json` (вишнёвая роща, пышные пещеры, глубинная тьма, пустыня, тайга/снег, океан/пляж, джунгли, болото, цветочный лес, горы, Незер, Энд, грибной остров и др.).
  3. **Block Palette Probe (`5×4×5` around companion):** костёр, проигрыватель (играющий), стол зачарований, кровать, верстак, печь (горящая), цветы, пчелиный улей, аметистовая жеода, портал Незера/Энда, маяк, редкие руды (алмаз/изумруд/древние обломки), лава, рыхлый снег, кактус, спавнер и др.
  4. **Entity AABB Probe (`12m`):** дружелюбные животные (коты, волки, лисы, аксолотли, пчёлы, попугаи, аллей, панды, дельфины, жители, железный голем), враждебные мобы (крипер, эндермен, варден, ведьма, фантом, страж, гаст, блейз, пиглин, боссы).
  5. **Self Vitals & Gear Probe:** голод, низкое ХП, почти сломанный инструмент, полный инвентарь, новая броня, плавание, падение.
  6. **Structure & Depth Probe:** глубина `Y < 0` (deepslate), высота `Y > 150` (облака/вершины), темнота (`light <= 3` без факелов), дом (`HomeAttachmentMemory.isNearHome`).
- Все 6 проб складывают активные ключи в единый `Set<String> currentlyActive`.
- **`ReactionEdgeTracker`** (хранится в `ReactionHistoryMemory`, transient per-session):
  - Триггер попадает в список кандидатов **только при переходе `false -> true` (rising edge)** и только если до этого условие было `false` не менее `200t` (10 сек гистерезиса — защищает от дребезга на границе биома или радиуса костра).
  - Все одновременно сработавшие фронты передаются списком `List<String> risenCandidates` в `ReactionArbiter.tryTriggerBest(risenCandidates, ...)` — побеждает самый приоритетный незакулдауненный триггер без затенения!

### 2.3 Полное подключение 76 реакций на игрока (`PlayerActionReactionTracker`)
Создать `src/main/java/com/soulmate/core/reaction/PlayerActionReactionTracker.java` (вызывается каждые `10t` + событийные хуки):
- Подключить **100% ключей из всех 6 player JSON-пакетов** (`player_combat`, `player_work`, `player_movement`, `player_social`, `player_gear`, `player_coop`):
  - **Бой:** HP владельца `< 3♥`, спасение на 1 HP (clutch), блок щитом, крит-удар, убийство крипера/эндермена/босса, выстрел из лука, удар по Другу (friendly-fire), смерть и возрождение владельца.
  - **Работа:** добыча алмазов/железа/угля, срубленное дерево, сломанный инструмент в руке, быстрая стройка (`>= 6` блоков за `60t`), установка факела в темноте, крафт/зачарование/плавка/торг с жителем, удачный улов на удочку.
  - **Движение:** урон от падения, **MLG water/hay clutch** (смена падения на воду/сено с `fallDistance >= 5` без смерти!), горение/утопление/отравление, полёт на элитрах, верховая езда/лодка, серия прыжков, мирное приседание (`Shift` × 3 глядя на Друга).
  - **Социальное:** передача еды, игрок ест при голодном Друге, поедание гнилой плоти/паучьего глаза, цветок/торт в руке рядом с Другом, **зрительный контакт `>= 80t`** (игрок смотрит прямо в глаза Друга на дистанции `<= 4m`), уход в AFK (`>= 1200t` без движения) и возвращение из AFK, пластинка в проигрывателе.
  - **Снаряжение и режим дня:** надевание алмазной/незеритовой брони, бой без брони, укладывание в кровать / пробуждение утром.
  - **Кооп-вехи:** совместная добыча, повышение уровня ветки, завершение сложного приказа.

---

## 3. Полное покрытие реакций анимациями (`48+` JSON-клипов) и частицами

1. Расширить `ReactionRuleDefinition` (в `com.soulmate.api.mind.reaction`, обратно совместимо — дефолтные значения при отсутствии полей в JSON):
   - `String clipId` (например `"soulmate:react_shiver_cold"`)
   - `String particleId` (например `"snowflake"`, `"heart"`, `"flame"`, `"note"`, `"happy_villager"`, `"angry_villager"`, `"enchant"`, `"soul"`, `""`)
   - `String traitStimulus` (опциональный ключ `TraitStimulus` для связи с `CharacterTraitBus` Этапа 20)
2. Создать `ReactionClipCatalog.java` — fallback-маппер по категориям/тегам/жестам, гарантирующий, что **ни одна из 183 реакций не останется без клипа анимации**.
3. Добавить **18 новых clean-room JSON-клипов** в `src/main/resources/assets/soulmate/soulmate/animations/` (итого `26 + 18 = 44..48+` клипов):
   - `react_shiver_cold.json` (дрожь от холода, скрещённые руки)
   - `react_fan_heat.json` (обмахивается рукой от жары в пустыне/Незере)
   - `react_gaze_sky.json` (запрокидывает голову к звёздам/рассвету/закату)
   - `react_cover_ears.json` (прикрывает уши при громе/взрыве/вардене)
   - `react_crouch_adore_mob.json` (приседает и умиляется котику/лисе/аксолотлю)
   - `react_gasp_ore.json` (вскрик восхищения при виде алмазов/изумрудов)
   - `react_yawn_stretch.json` (зевок и потягивание утром/поздней ночью)
   - `react_hungry_rub.json` (держится за живот при голоде)
   - `react_tease_laugh.json` (весёлый смех, прикрывая рот рукой)
   - `react_salute_respect.json` (уважительный салют при победе/крутой броне)
   - `react_admire_armor.json` (разглядывает снаряжение с кивком)
   - `react_recoil_disgust.json` (отшатывается от гнилой плоти/болота)
   - `react_flinch_hurt.json` (вздрагивает при боли/испуге игрока)
   - `react_relief_sigh.json` (выдох облегчения после боя/clutch)
   - `react_peek_curious.json` (любопытный наклон корпуса и головы вперёд)
   - `react_tiptoe_edge.json` (осторожная стойка у обрыва/лавы/Deep Dark)
   - `react_cheer_fist.json` (победный кулак вверх при улове/уровне)
   - `react_nod_warm.json` (тёплый кивок и улыбка при взгляде/приседании мира)
4. В `ContextualReactionService.applyTriggeredReaction`:
   - Воспроизводить клип через `SoulMateNetworking.broadcastPlayClip(companion, resolvedClipId, durationSec, 0.95f)`.
   - Спавнить 2–5 уместных частиц через `level.sendParticles(...)` (только если `config.reactions().enabled()`).
   - Публиковать соответствующий `TraitStimulus` в `CharacterTraitBus`.

---

## 4. Критерии приёмки и тесты (DoD)

1. Создать `src/test/java/com/soulmate/mind/Stage21ReactionCoverageAndClockTest.java`:
   - **Тест часов:** проверяет `WorldClockHelper` на `timeOfDay = 0` (`SUNRISE`), `2000` (`MORNING`), `6000` (`NOON` — **НИКОГДА** не `SUNSET`!), `12500` (`SUNSET`), `18000` (`STARRY_SKY`), а также `hasFixedTime = true` (возвращает `NONE`).
   - **Тест Rising-Edge и отсутствия затенения:** при одновременном `rain` + `campfire` + `diamond_ore` срабатывают все незакулдауненные фронты; повторный тик без сброса `>= 200t` не вызывает повторного срабатывания.
   - **Тест 100% покрытия триггеров и клипов:** загружает все 12 JSON-пакетов (`107` env + `76` player = `183` правила) и проверяет, что:
     - каждый `triggerKey` зарегистрирован в списке эмитируемых ключей `EnvironmentConditionProbes` или `PlayerActionReactionTracker`;
     - для каждого из 183 правил `ReactionClipCatalog.resolve(rule)` возвращает валидный `Identifier`, реально присутствующий в `assets/soulmate/soulmate/animations/*.json`.
2. `.\gradlew.bat build` — **BUILD SUCCESSFUL**, `checkApiIsolation: PASS`.
3. В клиенте: `/time set 6000` даёт дневную реакцию (никаких закатов утром/днём); реакции воспроизводят живые клипы анимации и частицы; все 18 новых клипов просматриваются в `/companion anim preview`.
