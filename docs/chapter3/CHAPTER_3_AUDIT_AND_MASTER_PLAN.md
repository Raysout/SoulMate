# Глава 3: Глобальный аудит проекта и мастер-план («Живой Друг — Полная связность, Hands-On интерактив и Глубокие поднавыки»)

**Дата аудита:** 2026-12-14  
**База:** Minecraft 26.3 Fabric (`splitEnvironmentSourceSets()`), Java 25, Gradle 9.8.2, Loom `1.19.7`, Addon API v1.0 (`checkApiIsolation` PASS, `177` JUnit 5 тестов PASS).  
**Архитектурные инварианты Главы 3:**
- **0 внешних жёстких зависимостей** (чистый Fabric + Fabric API; опциональная мягкая совместимость с `playerAnimator` через `MethodHandle` и `FGM 5.0.0+`).
- **0 внешних LLM / HTTP API** — все вызовы `OpenAiCompatProvider`, `LocalLlmProvider`, `AiSecretResolver`, `AiProviderAutoDetector` и вкладка `ChatUiTab` полностью удаляются; остаётся только мгновенный синхронный `< 0.5 ms` локальный NLU (`CompositionalNluEngine` + `OfflineFallbackProvider` + `EmotionAwareReplyComposer`), доступный через `@<Имя>`, `/sm` и `/companion say`.
- **100% Clean-Room** — собственный код и ассеты; `checkApiIsolation` = `0` импортов внутренних пакетов из `com.soulmate.api.**` (публичный контракт `com.soulmate.api.dialogue.*` сохраняется для обратной совместимости аддонов).
- **100% паритет локализации** `en_us.json` == `ru_ru.json`.
- **Thin Entity** — каждый класс `<= 300–400` LOC, разделение на модульные сервисы и ветки BT.

---

## 1. Результаты полного глобального аудита проекта (524 файла исходников и ресурсов)

### 1.1 Исправлено немедленно в ходе аудита (уже в рабочей ветке)
1. **[P0 — ИСПРАВЛЕНО] Ложный «закат утром/днём» в `ContextualReactionService.java:247`:**
   - **Причина:** Использовался `level.getGameTime() % 24000L` (монотонный счётчик тиков работы мира, не зависящий от `/time set`, `/time add` и сна в кровати), а также отсутствовала проверка `level.dimensionType().hasFixedTime()` (Незер/Энд).
   - **Фикс:** Заменено на истинные небесные часы Minecraft 26.3 `Math.floorMod(level.getOverworldClockTime(), 24000L)` с проверкой `!level.dimensionType().hasFixedTime()`. (В Этапе 21 это выносится в единый `WorldClockHelper` с поддержкой всех фаз суток и луны).
2. **[P2 — ИСПРАВЛЕНО] Мёртвый неиспользуемый файл `src/client/java/com/soulmate/client/ui/tabs/SkillsUiTab.java`:**
   - **Причина:** Остался после переноса дерева навыков на клавишу `[J]` (`CompanionSkillTreeScreen`) в Этапе 18.
   - **Фикс:** Файл удалён.

### 1.2 Системные баги и архитектурные разрывы, закрываемые в Этапах 19–24

| # | Приоритет | Подсистема / Файлы | Суть проблемы | В каком этапе закрывается |
|---|---|---|---|---|
| **A1** | **P0** | `DialogueService`, `OpenAiCompatProvider`, `LocalLlmProvider`, `ChatUiTab`, `SoulMateConfig` | Избыточная инфраструктура внешних LLM/API (HTTP-клиенты, автодетект, фоновые потоки, ключи, вкладка «Чат» в `[K]`), вызывающая задержки, ошибки 404/ConnectionRefused и перегружающая меню `[K]`. | **Этап 19** |
| **A2** | **P0** | `ContextualReactionService.detectEnvironmentTrigger` + `PlayerActionReactionTracker` | Из `107` JSON-правил среды реально подключено лишь `~14`, из `76` правил игрока — `~6`. Одиночный `return` позволяет дождю/костру/Незеру полностью затенять все остальные реакции. Нет детектора фронта (`false -> true` rising-edge) и гистерезиса сброса. | **Этап 21** |
| **A3** | **P0** | `InteractionDirector`, `CompanionRadialOrdersScreen`, клиентский рендер рук | Мини-катсцены воспроизводятся «на месте» без подхода к игроку, без фазы приглашения и без реального Hands-On интерактива в геймплее; у игрока нет анимации рук от первого лица при поглаживании/объятиях/подарке. | **Этап 22** |
| **A4** | **P1** | `PsycheUiTab`, `SaveCharacterAxesC2SPayload`, `OnboardingScreen`, `EmotionPersonalityMemory` | Характер можно вручную переключить 4 пресетами; нет единой шины влияния микро-действий на характер; нет защиты от спама (50 объятий подряд мгновенно заполняют шкалу). | **Этап 20** |
| **A5** | **P1** | `BranchProgressionMemory`, `SkillRegistry`, `InventoryComponent`, `WorldChestToolService`, `CompanionSkillTreeScreen` | 8 жизненных веток и `SkillRegistry` слабо связаны; нет поуровневого освоения тиров инструментов (`WOOD -> STONE -> IRON -> DIAMOND -> NETHERITE`) и глубоких прикладных поднавыков (авто-посадка саженцев, компостер, рыбалка `FishWaterTask`, печи, активный щит). | **Этап 23** |
| **A6** | **P1** | `ContextualReactionService` + `CompanionAnimationClipRegistry` | Большинство из 183 реакций не воспроизводят выразительных клипов анимации и частиц (используется лишь пара базовых `Gesture`). | **Этап 21** |
| **A7** | **P1** | `WorldCompanionManager`, `RelationshipMemory`, `InteractionDirector` | При заходе в мир / возвращении после долгой разлуки Друг не подходит поздороваться и не спрашивает согласия на близкие действия (*«Можно тебя обнять?»*). | **Этап 24** |

---

## 2. Исследование и выбор библиотек для анимаций, катсцен и Hands-On интерактива

### 2.1 Референс интерактива: **Hands-On Delight**
Мод **Hands-On Delight** (и аналогичные diegetic / in-world interaction моды) задаёт эталон телесного взаимодействия без всплывающих модальных окон:
- Всё происходит **прямо в игровом мире** в реальном времени без паузы и затемнения экрана.
- Персонаж сам занимает удобную позицию рядом с игроком и принимает позу приглашения (наклоняет голову для поглаживания, поднимает ладонь для «дай пять», раскрывает руки для объятий).
- Игрок физически взаимодействует через прицел и руки от первого лица (зажимает ЛКМ и водит мышью по голове/щеке/плечу, ударяет по поднятой ладони, зажимает объятие или передаёт предмет из руки в руку), видя движение **собственных рук от первого лица** и синхронную мимику/анимацию Друга.

### 2.2 Выбор анимационной архитектуры под Minecraft 26.3 Fabric

| Вариант | Плюсы | Минусы для SoulMate (MC 26.3) | Вердикт |
|---|---|---|---|
| **GeckoLib / AzureLib** | Готовый Bedrock-плеер моделей | Ломает стандартную `PlayerModel` Друга, ванильную броню, slim/classic скины игроков, `BuiltinFemaleChestLayer` и `FGM 5.0.0+`. | **НЕ использовать** |
| **Собственный 4-слойный `ProceduralAnimationEngine` v2 + Client Mixin `ItemInHandRenderer`** | 100% совместимость с `PlayerModel`, бронёй, FGM, MC 26.3; 0 внешних зависимостей; 4 слоя смешивания (`FULL_BODY`, `UPPER_BODY`, `HEAD_ONLY`, `ADDITIVE_EMOTION`); полный контроль над руками игрока от 1-го лица (Hands-On Delight стиль) и `tools/anim_studio/`. | Требует ~1 клиентского Mixin для 1st-person рук (`FirstPersonInteractionHandMixin`). | **ОСНОВНОЙ ВЫБОР (Ядро)** |
| **Fabric `playerAnimator` (опциональный soft-compat)** | Если у игрока установлен `playerAnimator`, позволяет анимировать модель **самого игрока от 3-го лица** (F5 / мультиплеер) во время объятий, «дай пять» и танца. | Не является обязательной зависимостью; без него мод обязан работать на 100%. | **ОПЦИОНАЛЬНЫЙ SOFT-COMPAT** (`PlayerAnimatorBridge` через `MethodHandle` при `FabricLoader.isModLoaded("playeranimator")`) |

> **Итог для агента:** Никаких новых обязательных зависимостей в `build.gradle` добавлять **не нужно**. В Этапе 22 регистрируется клиентский `soulmate.client.mixins.json` с `FirstPersonInteractionHandMixin` (для 1st-person рук игрока) и опциональный `PlayerAnimatorBridge` (без compile-зависимости) для 3rd-person анимации игрока при наличии мода `playerAnimator`.

---

## 3. Карта полной связности систем (Unified Architecture Map)

```mermaid
flowchart LR
    Action["Микро-действия мира и игрока<br/>(Задачи, Бой, Подарки, Еда,<br/>Реакции, Катсцены, Согласие)"]
    Action --> TraitBus["CharacterTraitBus<br/>(3-слойный анти-спам баланс)"]
    TraitBus --> Psyche["EmotionPersonalityMemory<br/>(12 эмоций + 4 оси + 6 качеств<br/>+ Архетип + Топ-3 драйвера)"]
    Psyche --> Behavior["Поведение и Тон<br/>(OrderAcceptance, NLU Reply,<br/>Проактивные приветствия,<br/>Запрос согласия)"]
    Action --> Obs["Observational Learning<br/>(8 веток Lv.0..10)"]
    Obs --> SubSkills["52 Поднавыка + ToolGate<br/>(WOOD -> NETHERITE + Умения)"]
    SubSkills --> BT["Behavior Tree<br/>(Приоритет 100..400)"]
    Reactions["WorldClock + 6 Проб + Rising-Edge<br/>(107 env + 76 player)"] --> Clips["48+ JSON Клипов + Частицы<br/>(4-слойный ProceduralEngine)"]
    Reactions --> TraitBus
    Consent["ProactiveGreeting + ConsentPrompt<br/>([Y] Да / [N] Не сейчас)"] --> Cutscene["InteractiveCutsceneDirector<br/>(BT Priority 150 + 1st-Person Mixin)"]
    Cutscene --> TraitBus
```

---

## 4. Индекс поэтапных спецификаций Главы 3 (Этапы 19–24)

Каждый этап оформлен в виде отдельного подробного ТЗ для агента-разработчика:

1. **[Этап 19 — Аудит-фиксы, полное удаление LLM/API и `ChatUiTab`](file:///d:/VibeCode%20Projects/MC%20mods/SoulMate/docs/chapter3/STAGE_19_AUDIT_FIXES_AND_LLM_REMOVAL.md)**
2. **[Этап 20 — Эмерджентный характер, удаление ручного выбора и Единая шина `CharacterTraitBus`](file:///d:/VibeCode%20Projects/MC%20mods/SoulMate/docs/chapter3/STAGE_20_EMERGENT_CHARACTER_AND_UNIFIED_LINKING.md)**
3. **[Этап 21 — Переработка всех 183 триггеров реакций (WorldClock + Rising-Edge) и 48+ анимаций](file:///d:/VibeCode%20Projects/MC%20mods/SoulMate/docs/chapter3/STAGE_21_REACTION_TRIGGERS_AND_FULL_ANIMATION_COVERAGE.md)**
4. **[Этап 22 — Hands-On интерактивные катсцены в геймплее и Mixin рук от 1-го лица](file:///d:/VibeCode%20Projects/MC%20mods/SoulMate/docs/chapter3/STAGE_22_HANDS_ON_INTERACTIVE_CUTSCENES.md)**
5. **[Этап 23 — Полная переработка навыков: 8 категорий, 52 поднавыка и тиры инструментов](file:///d:/VibeCode%20Projects/MC%20mods/SoulMate/docs/chapter3/STAGE_23_DEEP_SUBSKILLS_AND_TOOL_TIERS.md)**
6. **[Этап 24 — Проактивные приветствия, запросы согласия, финальный баланс и аудит](file:///d:/VibeCode%20Projects/MC%20mods/SoulMate/docs/chapter3/STAGE_24_PROACTIVE_GREETINGS_CONSENT_AND_BALANCE.md)**
