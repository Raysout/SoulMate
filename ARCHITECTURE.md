# Архитектура мода SoulMate (Minecraft 26.3, Fabric)

> Живой документ (Single Source of Truth). Обновляется при любых изменениях пакетов, реестров, ключей `Blackboard`, сетевых пакетов или контрактов расширений.

---

## 1. Главные архитектурные принципы

1. **Thin Entity Pattern:** `CompanionEntity` хранит только ссылки на компоненты (`ProfileComponent`, `InventoryComponent`, `SkillComponent`, `MoodComponent`, `TaskQueueComponent`), `BehaviorTreeRunner` и стандартные хуки сущности Minecraft. Вся бизнес-логика живёт в BT-узлах, сервисах и реестрах.
2. **Behavior Tree (BT) + Typed Blackboard — единственный мозг Друга:**
   - Решения принимаются только в BT-узлах.
   - Обмен данными между сенсорами, приказами, запросами, навыками, чатом и BT идёт через типизированный `Blackboard` по ключам `MemoryKey<T>` (с namespace-ID). Никаких скрытых ссылок между узлами.
3. **Registry-First (Единый источник правды):**
   - Описание каждого действия в `CompanionTaskRegistry` одновременно управляет:
     1. построением BT-поддерева выполнения (`buildSubtree`);
     2. отображением кнопки и параметров в UI;
     3. проверкой требований в дереве навыков;
     4. генерацией схемы инструментов (Tool Schema) для ИИ-чата.
   - Добавление нового действия в реестр автоматически делает его доступным в BT, UI и ИИ-чате.
4. **Addon-Friendly Foundation (в духе Create, без преждевременного мультимодульного Gradle):**
   - Fabric entrypoint `"soulmate_addon"` → интерфейс `com.soulmate.api.SoulMateAddon`.
   - `SoulMate` регистрирует свои встроенные фичи через тот же `SoulMateRegistries`, что и внешние аддоны (dogfooding).
   - Везде используются namespace-идентификаторы (`soulmate:...`), пакет `com.soulmate.api.*` полностью изолирован от внутренних реализаций (`core/`, `feature/`, `client/`).
   - Data-driven контент загружается из `data/<namespace>/soulmate/...`, а задачи опираются на теги Minecraft (`#minecraft:logs`, `#soulmate:companion_edible` и т.п.) для автоматической совместимости с другими модами.
5. **Строгое разделение `common` / `client` / `compat`:**
   - Серверная и общая логика не ссылаются на клиентские классы.
   - Клиент ↔ сервер общаются через версионированные `CustomPacketPayload` (с явной версией протокола).
   - Опциональные интеграции (`compat/gender`) полностью изолированы.

---

## 2. Структура пакетов

```text
src/main/java/com/soulmate/
├── SoulMateMod.java                      // Common entrypoint: реестры, сущность, пакеты, события, загрузка soulmate_addon
├── api/                                  // ПУБЛИЧНЫЕ КОНТРАКТЫ ДЛЯ АДДОНОВ (без ссылок на core/feature/client)
│   ├── SoulMateAddon.java                // Точка входа для аддонов (Fabric entrypoint "soulmate_addon")
│   ├── SoulMateRegistries.java           // Публичный фасад регистрации для ядра и сторонних аддонов
│   ├── event/                            // SoulMateEvents (спавн, до/после задачи, XP, до/после ответа ИИ)
│   ├── bt/                               // BtNode, BtStatus, BtContext, MemoryKey<T>, BehaviorBranch, CompanionSensor
│   ├── mind/                             // WorldSituation, OwnerActivity, PointOfInterest, CompanionEmote, ExpressionState (Posture/Gesture/ExpressionMood), MindState, CompanionVitals, CompanionStance, CompanionMechanic, BrainEvent, ReactionRule, PersonalityProfile, ImpulseCategory, SpatialMemoryView, OwnerHeldCategory, MemoryEvent, EpisodicMemoryView, ImpulseScore, UtilityImpulse
│   ├── view/                             // Читабельные доменные суб-фасады CompanionView: Body/Motor/World/Bag/Social/Mind/OrderControl
│   ├── pathing/                          // MoveStep, MovementRule (pluggable A* rules), PathCapabilities, TerrainView
│   ├── tactical/                         // TacticalAdvisor, TacticalContext, TacticalPlan (BtNode), CompanionReflex
│   ├── skill/                            // SkillModifierQuery (Этап 5 seam; SkillDefinition/SkillEffect — Roadmap Stage 5)
│   ├── task/                             // CompanionTaskDefinition, TaskParamSpec, TaskInstance
│   ├── request/                          // CompanionRequestHandler, RequestContext, RequestResult
│   ├── dialogue/                         // (Roadmap Stage 6) DialogueProvider, DialogueContext, DialogueResponse, ActionIntent
│   └── appearance/                       // GenderProfile, VoicePack, SkinSource
├── core/                                 // Ядро и персистентность
│   ├── brain/                            // CompanionBrain (6-слойный когнитивный оркестратор + фазовый сдвиг тиков), BodyLanguageController, OwnerBehaviorTracker, GazeController
│   ├── entity/                           // CompanionEntity (тонкая сущность + NBT + SynchedEntityData ExpressionState), CompanionEntityView, CompanionSubViews, SoulMateEntities
│   ├── state/                            // WorldCompanionManager (Player UUID -> CompanionRecord{UUID, GlobalPos, profile, mindState, vitals, stance, personality, spatialMemory, longTermMemory, memoryModules})
│   ├── component/                        // ProfileComponent, MindStateComponent, VitalsComponent, BrainMemoryCodecs (Memory v2 DFU), InventoryComponent, ItemPolicy (+ ChestCategory + Gift защита), TaskQueueComponent, RequestQueueComponent
│   ├── mechanics/                        // Pluggable CompanionMechanic модули: HungerMechanic, AutoArmorMechanic
│   ├── pathing/                          // CompanionNavigationService (переиспользуемый probeTerrain), CompanionSwimController, AStarPathExecutor, Travel/DoorGate/TerrainActionStepHandler, ScaffoldTracker, PathDebugRenderer
│   ├── world/                            // WorldPerceptionService, WorldInteractionService (3D A* бой + лук/арбалет + физический Mini-GOAP), WorldBaseAndVehicleService (сундук базы, сон, лодки/вагонетки), ReflexPerceptionService, WorldSituationSampler (ChunkSection air-skip + TTL-кэш)
│   └── util/                             // BudgetedBlockScanner, ServerTaskScheduler, SoulMateTags
├── ai/                                   // Гибридный Когнитивный Мозг v2.5 (Memory v2): BT (onPause/Resume) + Utility AI + 3D A* + тактики + рефлексы
│   ├── mind/                             // Pure-Java когнитивное ядро: EpisodicMemory, Dimension-Aware SpatialMemory (многосундучность, NETHER_PORTAL, DangerZones, ресурсы), LongTermMemory (вехи/статистика/питомцы в NBT), MemoryStore + WaypointMemory (плагинная память), BrainEventBus, UtilityDirector (+ Adaptive Personality/Stance), UtilityBranchNode, pattern/PatternBuilder + impulse/ (12 UtilityImpulse)
│   ├── pathing/                          // AStarPathfinder (NodeMinHeap + конфигурируемый бюджет + Best-Partial-Path), DynamicPathPenalties (Failure Heatmap + ThreatZones), TerrainAnalyzer, PathCosts + rules/ (5 MovementRule + Water Plunge)
│   ├── tactical/                         // GatherScaffoldBlocksAdvisor, GatherScaffoldActionNode, PersonalSpaceSolver, ThreatEvaluator
│   ├── reflex/                           // ExtinguishFireReflex, YieldToBuilderReflex, EscapeEnclosureReflex
│   ├── bt/
│   │   ├── engine/                       // BehaviorTreeRunner (LOD-троттлинг + phase-aligned staggering + delta-time), Blackboard, BtDebugger
│   │   ├── composite/                    // SelectorNode, SequenceNode, ParallelNode, PrioritySelectorNode
│   │   ├── decorator/                    // CooldownNode, TimeoutNode
│   │   ├── leaf/                         // Атомарные листья: MoveToPosNode, BreakBlockNode, CollectDropsNode, ReturnToOwnerNode, DepositOrOfferItemsNode, FollowOwnerNode, FrontierExploreHelper...
│   │   └── RootCompanionTreeFactory.java // Динамическая сборка главного дерева из BehaviorBranchRegistry
│   └── sensor/                           // Периодические сенсоры мира (обновляют Blackboard по расписанию)
├── registry/                             // Центральные реестры (ключи — namespace ID)
│   ├── BehaviorBranchRegistry.java       // Ветки главного BT с числовым приоритетом
│   ├── SensorRegistry.java               // Сенсоры мира
│   ├── CompanionTaskRegistry.java        // Реестр приказов (BT + UI + будущие Skills/AI schema)
│   ├── RequestHandlerRegistry.java       // Реестр сценариев функции «Попросить»
│   ├── TacticalAdvisorRegistry.java      // Приоритетный реестр тактических советников (возвращают исполняемый BtNode)
│   ├── ReflexRegistry.java               // Приоритетный реестр проактивных рефлексов (ReflexBranchNode, priority 80)
│   ├── UtilityImpulseRegistry.java       // Реестр автономных Utility-импульсов (UtilityBranchNode, priority 400)
│   ├── ReactionRuleRegistry.java         // Реестр не прерывающих микро-реакций (BrainEventBus)
│   ├── CompanionMechanicRegistry.java    // Реестр периодических механик (HungerMechanic, AutoArmorMechanic, аддоны)
│   ├── MemoryModuleRegistry.java         // Реестр плагинных модулей памяти (WaypointMemory и любые модули аддонов — авто-NBT, события, диалог)
│   ├── MovementRuleRegistry.java         // Приоритетный реестр правил 3D A* (zero-allocation array cache)
│   ├── GenderProfileRegistry.java        // Реестр полов и привязанных VoicePack
│   ├── SkinSourceRegistry.java           // Реестр источников скинов (preset, local file, player)
│   └── (Roadmap Stage 5) SkillRegistry   // Запланировано на Этап 5 (seam: SkillModifierQuery)
├── feature/                              // Изолированные реализации фич
│   ├── tasks/                            // ChopWoodTask, FindFoodTask, MineBlocksTask (физический Mini-GOAP + активная разведка 50–100 блоков)
│   ├── requests/                         // AskForItemRequest, AskForHelpRequest, AskToGatherRequest
│   └── (Roadmap Stage 5-6) skills/, dialogue/ // Запланированы на Этапы 5 и 6
├── network/                              // Payloads C2S и S2C (PROTOCOL_VERSION = 4)
├── config/                               // SoulMateConfig (config/soulmate.json: A* лимиты, телепорт, голод, автоброня, кэши, радиус разведки)
├── command/                              // Команды (/companion debug, recall, menu, stance, pathdebug, voices)
├── compat/                               // Изолированная опциональная совместимость (common)
│   └── gender/                           // WildfireGenderCompat (mod_id "female_gender_mod"), FemaleGenderCompatConfig (JSON)

src/client/java/com/soulmate/client/      // Строго клиентский код (splitEnvironmentSourceSets() в Loom!)
├── SoulMateClientMod.java
├── audio/                                // CustomVoiceAudioPlayer
├── compat/gender/                        // WildfireGenderBridge (zero-compile-dep MethodHandle мост к Female Gender Mod 5.0.0+)
├── network/                              // SoulMateClientNetworking
├── render/
│   ├── CompanionEntityRenderer.java      // Базовый рендер гуманоида (classic + slim + все внешние слои)
│   ├── CompanionModel.java               // HumanoidModel с поддержкой slim/wide и поз
│   ├── CompanionVisualLayerRegistry.java // Расширяемый реестр слоёв модели
│   └── layers/
│       ├── BuiltinFemaleChestLayer.java  // Встроенный настраиваемый женский слой (уступает при активном мосте FGM)
│       └── FemaleGenderCompatLayer.java  // Делегирует рендер нативным GenderLayer + GenderArmorLayer мода Female Gender Mod
├── skin/                                 // AsyncSkinManager (кэш DynamicTexture по SHA-256, валидация 64x64, slim/wide)
└── screen/                               // OnboardingScreen, FemaleGenderCompatScreen, CompanionMenuScreen (скролл + 100% i18n)

src/gametest/java/com/soulmate/gametest/  // Модульный живой ClientGameTest (MC 26.3)
├── Stage1ClientGameTest.java             // Тонкий оркестратор + Stage 1-2 + World Reload Persistence
├── GameTestSupport.java                  // Общие хелперы, команды, скины/голос
├── OrdersAndRequestsScenarios.java       // Stage 3 приказы + Stage 4 просьбы + 27-slot GUI
├── NavigationAndSwimmingScenarios.java   // 3D A* препятствия, тактики, рефлексы, плавание
└── BrainV2AndCombatScenarios.java        // Brain v2-v2.4, физический Mini-GOAP, живой бой (Зомби/Крипер/Лук), сундук, лодка, активная разведка
```

---

## 3. Приоритетная структура главного BT (`RootCompanionTreeFactory`)

Главное дерево собирается динамически из `BehaviorBranchRegistry` в `PrioritySelectorNode`, отсортированный по числовому приоритету. Верхние ветки могут прерывать нижние при появлении критического события с обязательным вызовом `onStop()` у прерванного узла. Интервалы `100..500` оставляют место для сторонних аддонов:

| Приоритет | Ветка | Назначение |
|---:|---|---|
| **80** | Проактивные рефлексы (`ReflexBranchNode`) | Мгновенные рефлексы из `ReflexRegistry` (тушение огня, шаг в сторону при стройке владельца, выход из ямы). |
| **100** | Самосохранение (`Survival`) | Уклонение от лавы/утопления, поедание еды при низком HP, телепорт/возврат к игроку при критической дистанции. |
| **200** | Срочный запрос (`ActiveRequest`) | Обработка активного запроса «Попросить» (подойти, передать предмет, прикрыть). |
| **300** | Активный приказ (`ActiveTask`) | Динамически запускает BT-поддерево из `CompanionTaskRegistry.buildSubtree(activeTask)`. |
| **400** | Когнитивная автономия (`UtilityBranchNode`) | `UtilityDirector` оценивает все импульсы из `UtilityImpulseRegistry` (`0.0..1.0` + гистерезис + `minCommit` + кулдауны): защита владельца (`≤ 8` блоков), сопровождение, спокойное ожидание и любые будущие привычки/реакции. |

---

## 4. Жизненный цикл Друга и краевые случаи (Lifecycle & Edge Cases)

Чтобы избежать дублирования сущностей, потери компаньона и багов в мультиплеере/переходах, зафиксированы следующие контракты:

1. **Привязка и защита от дублирования (`WorldCompanionManager`):**
   - Хранит на уровне мира (`SavedData`) запись `CompanionRecord` для каждого `Player UUID`: `companionUuid`, последнее известное `GlobalPos` (измерение + координаты чанка), сериализованную резервную копию профиля/навыков/инвентаря и статус (`ALIVE`, `RESPAWNING`).
   - Если `level.getEntity(companionUuid)` возвращает `null` — это **не** повод сразу спавнить нового Друга (чанк может быть просто выгружен!). Сначала проверяется `GlobalPos` / загрузка чанка или выполняется безопасный перенос/пересоздание со снятием старой сущности при её загрузке (проверка актуальности UUID/generation ID).
2. **Смена измерения (Overworld ↔ Nether ↔ End):**
   - При переходе игрока в другое измерение Друг безопасно переносится рядом с игроком (с короткой задержкой после смены измерения, если он не в режиме ожидания/оставлен на базе).
3. **Смерть Друга (по умолчанию — не перманентная):**
   - При гибели Друг **не** теряется навсегда: его профиль, навыки и (по умолчанию) инвентарь сохраняются в `WorldCompanionManager`, а сам Друг возрождается рядом с игроком после короткого кулдауна (настраивается в конфиге; при желании позже можно включить дроп инвентаря).
4. **Перезаход в мир и очередь приказов (`TaskQueueComponent`):**
   - Профиль, навыки, настроение, инвентарь и **очередь приказов (`TaskQueueComponent.Snapshot`)** персистентны (сохраняются в `CompanionEntity` через DFU `Codec` и восстанавливаются при перезаходе/перезапуске сервера).
   - Срочные запросы (`RequestQueueComponent`) остаются эфемерными (не переживают перезапуск сервера).
5. **Хранение и синхронизация скинов (`AsyncSkinManager`):**
   - Пресеты хранятся в ресурсах мода (`assets/soulmate/textures/entity/skins/...`).
   - Пользовательские локальные скины валидируются и пережимаются на клиенте в `64×64` PNG (≤ 24 КБ), отправляются на сервер, сохраняются на сервере по хешу SHA-256 (`<world>/soulmate/skins/<hash>.png`) и рассылаются клиентам по запросу/хешу с локальным кэшированием `DynamicTexture`.
6. **Женская модель и броня:**
   - `BuiltinFemaleChestLayer` берёт UV-текстуру прямо с текущего скина Друга, корректно анимируется с торсом и автоматически скрывается/упрощается при надетом нагруднике (`EquipmentSlot.CHEST`), чтобы исключить клиппинг.

---

## 5. Платформенные особенности Minecraft 26.3 Fabric (Java 25)

> Все конкретные версии (`fabric-loom`, `fabric-loader`, `fabric-api`) и точные имена классов **обязательно проверяются на Этапе 0** и фиксируются в `MODLOG.md` и в этом разделе.

1. **Java 25 и необфусцированный Minecraft (26.1+):**
   - Начиная с 26.1+, Minecraft поставляется без обфускации с официальными именами Mojang.
   - Используй актуальный `fabric-loom` под 26.3 из свежего шаблона `https://fabricmc.net/develop/template/`.
   - **НЕ добавляй блок `mappings`** (иначе Gradle упадёт), используй стандартные `implementation` / `compileOnly` вместо устаревших `modImplementation` и стандартную задачу `jar` вместо `remapJar` (перепроверить по шаблону 26.3 на Этапе 0).
   - Целевой тулчейн Gradle: **Java 25**.
2. **Уточнение имени класса namespace-идентификатора:**
   - На Этапе 0 проверь в зависимостях Minecraft 26.3 точное имя класса (`net.minecraft.resources.Identifier` vs `net.minecraft.resources.ResourceLocation`), зафиксируй его в `MODLOG.md` и используй единообразно по всей кодовой базе.
3. **Известная ловушка события `JOIN` в Fabric на 26.3:**
   - Событие входа игрока срабатывает до полной инициализации игрока в списке сервера. Спавн/проверку Друга и отправку пакета `Onboarding UI` **откладывай на ~10 тиков** через `ServerTaskScheduler`.
4. **Сетевые лимиты:**
   - Максимальный размер C2S `CustomPacketPayload` в Minecraft — 32 КБ (`32767` байт). Проектируй пакеты скинов и конфигов с учётом этого лимита (≤ 24 КБ).
5. **Звуки:**
   - Только **mono `.ogg`** для корректного 3D-позиционирования и затухания.

---

## 6. Живые таблицы реестров и ключей Blackboard

*(Заполняется и обновляется агентом начиная с Этапа 1)*

### Зафиксированные версии (Этап 0, подтверждено 2026-12-06)
- Minecraft: `26.3` (unobfuscated, Mojang names)
- Fabric Loader: `0.20.1`
- Fabric API: `0.169.0+26.3`
- Fabric Loom: `1.19.7` (`net.fabricmc.fabric-loom`, `splitEnvironmentSourceSets()`)
- Gradle Wrapper: `9.8.2`
- Java Toolchain: `Java 25` (проверено на OpenJDK `25.0.5.1+2`)
- Класс ID: `net.minecraft.resources.Identifier` (`Identifier.fromNamespaceAndPath`)

### Ключи `Blackboard` (`MemoryKey<T>`)
- `soulmate:owner_present` (`Boolean`, TTL 20 тиков) — онлайн ли владелец и находится ли в том же измерении (`OwnerSensor`).
- `soulmate:owner_distance_sq` (`Double`, TTL 20 тиков) — квадрат расстояния до владельца (`OwnerSensor`).
- `soulmate:owner_pos` (`String`, TTL 20 тиков) — округлённые координаты владельца для диагностики (`OwnerSensor`).
- `soulmate:companion_pos` (`String`, TTL 20 тиков) — округлённые координаты Друга для диагностики (`OwnerSensor`).
- `soulmate:task_target_pos` (`BlockPos3i`) — текущая целевая позиция блока/ресурса для переиспользуемых листьев `MoveToPosNode` и `BreakBlockNode`.
- `soulmate:task_chest_pos` (`BlockPos3i`) — целевая позиция базового сундука для физического Mini-GOAP подхода за инструментом.
- `soulmate:task_progress_count` (`Integer`) — счётчик прогресса активного приказа.

### Зарегистрированные точки расширения
- **Fabric entrypoint `"soulmate_addon"`** → `com.soulmate.api.SoulMateAddon` (встроенный `com.soulmate.core.SoulMateCoreAddon` использует те же публичные контракты — dogfooding).
- **Публичные интерфейсы `com.soulmate.api.*`:**
  - `CompanionView`, `SoulMateRegistries`, `SoulMateEvents` (`onCompanionSpawned`, `onCompanionDied`, `onTaskStarted`, `onTaskCompleted`, `onTaskFailed`, `onRequestHandled`)
  - `bt`: `BtNode`, `BtContext`, `BtBlackboard`, `MemoryKey<T>`, `BehaviorBranch`, `CompanionSensor`, `BlockPos3i`, `BudgetedScanCursor`, `FoodTarget`
  - `pathing`: `CellType`, `MoveStep` (13 явных типов переходов), `PathCapabilities`, `PathResult`, `PathStepStatus`, `TerrainView`
  - `task`: `CompanionTaskDefinition`, `TaskParamSpec`, `TaskInstance`
  - `request`: `CompanionRequestHandler`, `RequestContext`, `RequestInstance`, `RequestResult`, `ActiveRequest`
  - `appearance`: `GenderProfile`, `VoicePack`, `VoiceEvent`, `SkinModelType`, `SkinRef`, `SkinSource`
- **Ядровая 3D A* навигация (`com.soulmate.ai.pathing.*` + `com.soulmate.core.pathing.*`):**
  - Pure-Java ядро: `PathCosts`, `TerrainAnalyzer` (анализ 2-блочного роста, углов, обрывов ≤ 3, опасностей, дверей/калиток/кнопок/рычагов, мостов, столбов, проламывания), `AStarPathfinder` + `BudgetedJob` (64 узла/серверный тик, 3D Octile-эвристика, `long`-упаковка координат).
  - Интеграция в ядро: `MinecraftTerrainView` (кэш + `MutableBlockPos`), `AStarPathExecutor` (плавное 20 Hz исполнение, авто-закрытие дверей/калиток/рычагов за собой), `CompanionNavigationService` (основная навигация для `MoveToPosNode`, `FollowOwnerNode`, `ReturnToOwnerNode`, `FindFoodTask`, диагностика в `/companion debug` и частицы `/companion pathdebug`).
- **Реестр `BehaviorBranchRegistry`:**
  - `soulmate:reflex` (приоритет `80`, `ReflexBranchNode`)
  - `soulmate:survival` (приоритет `100`, `SurvivalNode`)
  - `soulmate:active_request` (приоритет `200`, `ActiveRequestBranchNode`)
  - `soulmate:active_task` (приоритет `300`, `ActiveTaskBranchNode`)
  - `soulmate:utility_autonomy` (приоритет `400`, `UtilityBranchNode` → `UtilityDirector`)
- **Реестр `UtilityImpulseRegistry` (12 подключаемых автономных привычек и реакций без правки ядра):**
  - `soulmate:protect_owner` (`ProtectOwnerImpulse`, строгий защитный радиус `≤ 8` блоков, 3D A* преследование/отход, щит с фиксацией взгляда против крипера/скелета, дальний бой из лука/арбалета)
  - `soulmate:eat_when_hungry` (`EatWhenHungryImpulse`, самообслуживание шкалы голода из инвентаря)
  - `soulmate:sleep_nearby` (`SleepNearbyImpulse`, совместный сон в ближайшей свободной кровати или караул рядом с спящим владельцем)
  - `soulmate:ride_vehicle` (`RideVehicleWithOwnerImpulse`, совместная посадка в лодку/вагонетку за игроком и авто-высадка)
  - `soulmate:social_greeting` (`SocialGreetingImpulse`, ответ на двойной `Shift-Shift` владельца + эмоции + рост доверия)
  - `soulmate:care_for_owner` (`CareForOwnerImpulse`, проактивно делится едой с раненым/голодным владельцем)
  - `soulmate:deposit_base_chest` (`DepositToBaseChestImpulse`, авто-разгрузка переполненного рюкзака (`≥ 80%`) в базовый сундук с сохранением экипировки и резерва)
  - `soulmate:shelter_from_rain` (`ShelterImpulse`, укрывается под ближайшей крышей в дождь, не отставая от владельца)
  - `soulmate:curiosity` (`CuriosityImpulse`, спокойный интерес к костру/верстаку/сундуку/кровати/цветку с длинным кулдауном)
  - `soulmate:follow_owner` (`CompanionFollowImpulse`)
  - `soulmate:stay_near_anchor` (`StayNearAnchorImpulse`, удержание позиции в режиме `STAY`)
  - `soulmate:ambient_idle` (`AmbientIdleImpulse`)
- **Реестр `SensorRegistry`:** `soulmate:owner_sensor` (интервал `4` тика, `OwnerSensor`), `soulmate:situation_sensor` (интервал `10` тиков, `SituationSensor` → `WorldSituation` + `EpisodicMemory`).
- **Реестр `CompanionMechanicRegistry`:** `soulmate:hunger` (`HungerMechanic`), `soulmate:auto_armor` (`AutoArmorMechanic` + авто-щит в `OFFHAND`).
- **Реестр `GenderProfileRegistry`:** `soulmate:male` (WIDE), `soulmate:female` (SLIM, `femaleModel=true`).
- **Реестр `VoicePackRegistry`:** встроенные `soulmate:voice_male_default` / `soulmate:voice_female_default` + авто-сканирование пользовательских паков в `config/soulmate/voices/<pack_id>/`.
- **Реестр `SkinSourceRegistry`:** `soulmate:preset`, `soulmate:file` (валидируемый PNG ≤ 24 КБ по SHA-256), `soulmate:player`.
- **Датапак-теги:** `#soulmate:companion_edible`, `#soulmate:companion_forbidden_food`, `#soulmate:path_breakable`, `#soulmate:mine_denylist`.
- **Клиентский реестр `CompanionVisualLayerRegistry`:** `soulmate:builtin_female_chest` (`BuiltinFemaleChestLayer`) + условный `soulmate:wildfire_gender_compat`.
- **Сетевые пакеты (`PROTOCOL_VERSION = 4`):** `open_onboarding`, `open_menu` (включая `stance` и `foodLevel`), `open_inventory`, `profile_sync`, `save_profile`, `upload_skin` (≤ 24 КБ), `request_skin`, `skin_data`, `skin_request_status`, `play_voice`, `issue_task`, `cancel_task`, `submit_request`, `set_stance`.
