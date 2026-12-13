# Архитектура мода SoulMate (Minecraft 26.3, Fabric)

> Живой документ (Single Source of Truth). Актуализирован по состоянию кодовой базы на коммите `6c820db` (2026-12-13). Обновляется при любых изменениях пакетов, реестров, ключей `Blackboard`, сетевых пакетов или контрактов расширений.

---

## 1. Главные архитектурные принципы

1. **Thin Entity Pattern:** `CompanionEntity` хранит только ссылки на компоненты (`ProfileComponent`, `InventoryComponent`, `MindStateComponent`, `VitalsComponent`, `TaskQueueComponent`, `RequestQueueComponent`), `CompanionBrain` (`BehaviorTreeRunner`) и стандартные хуки сущности Minecraft. Вся бизнес-логика живёт в BT-узлах, сервисах и реестрах.
2. **Behavior Tree (BT) + Typed Blackboard — единственный мозг Друга:**
   - Решения принимаются только в BT-узлах (включая `UtilityBranchNode` и `ReflexBranchNode`).
   - Обмен данными между сенсорами, приказами, запросами, навыками, чатом и BT идёт через типизированный `Blackboard` по ключам `MemoryKey<T>` (с namespace-ID). Никаких скрытых ссылок между узлами.
3. **Open-Closed & Registry-First (Единый источник правды для каждого этапа):**
   - **Ключевой инвариант всех этапов (0–10):** любая новая фича — новый приказ, просьба, модуль памяти, консолидатор, вкладка UI, HUD-виджет, навык, диалоговый провайдер, клип анимации, импульс, рефлекс или механика — подключается через публичный реестр, SPI-интерфейс или датапак/ресурспак **без переписывания логики ядра**.
   - Описание каждого действия в `CompanionTaskRegistry` одновременно управляет:
     1. построением BT-поддерева выполнения (`buildSubtree`);
     2. отображением кнопки и параметров в UI;
     3. проверкой требований в дереве навыков (`requiredSkills`);
     4. генерацией схемы инструментов (Tool Schema) для ИИ-чата.
4. **Addon-Friendly Foundation (в духе Create, без преждевременного мультимодульного Gradle):**
   - Common entrypoint `"soulmate_addon"` → `com.soulmate.api.SoulMateAddon` (и запланированный клиентский `"soulmate_client_addon"` → `com.soulmate.api.client.SoulMateClientAddon`).
   - `SoulMate` регистрирует свои встроенные фичи через тот же `SoulMateRegistries`, что и внешние аддоны (`SoulMateCoreAddon` — dogfooding).
   - Везде используются namespace-идентификаторы (`soulmate:...`), пакет `com.soulmate.api.*` полностью изолирован от внутренних реализаций (`core/`, `ai/`, `feature/`, `client/`).
   - Data-driven контент загружается из `data/<namespace>/soulmate/...`, а задачи опираются на теги Minecraft (`#minecraft:logs`, `#soulmate:companion_edible`, `#soulmate:companion_forbidden_food`, `#soulmate:path_breakable`, `#soulmate:mine_denylist`).
5. **Строгое разделение `common` / `client` / `compat`:**
   - Серверная и общая логика не ссылаются на клиентские классы (`splitEnvironmentSourceSets()` в Loom).
   - Клиент ↔ сервер общаются через версионированные `CustomPacketPayload` (`PROTOCOL_VERSION = 4`) с rate-limiting (`PacketRateLimiter`).
   - Опциональные интеграции (`compat/gender`) полностью изолированы и не требуют compile-time зависимостей.

---

## 2. Актуальная структура пакетов (`6c820db`)

```text
src/main/java/com/soulmate/
├── SoulMateMod.java                      // Common entrypoint: конфиг, звуки, сущность, сеть, soulmate_addon, серверные хуки
├── api/                                  // ПУБЛИЧНЫЕ КОНТРАКТЫ ДЛЯ АДДОНОВ (0 импортов из core/ai/feature/client)
│   ├── SoulMateAddon.java                // Fabric entrypoint "soulmate_addon"
│   ├── SoulMateRegistries.java           // Публичный фасад регистрации (14 реестров)
│   ├── CompanionView.java                // Единый фасад Друга (суб-фасады + 26 @Deprecated методов на удаление в Этапе 10)
│   ├── event/                            // SoulMateEvents (AutoCloseable подписки; Pre/Cancellable — Этап 10)
│   ├── bt/                               // BtNode, BtStatus, BtContext, BtBlackboard, MemoryKey<T>, BehaviorBranch, CompanionSensor, BlockPos3i, BudgetedScanCursor, FoodTarget
│   ├── mind/                             // WorldSituation, OwnerActivity, PointOfInterest, CompanionEmote, ExpressionState (Posture/Gesture/ExpressionMood), MindState, CompanionVitals, CompanionStance, CompanionMechanic, BrainEvent, ReactionRule, PersonalityProfile, ImpulseCategory, ImpulseScore, UtilityImpulse, EpisodicMemoryView, MemoryEvent, MemoryEventType, SpatialMemoryView, ChestCategory, ChestRecord, DangerZone, LongTermMemoryView, LongTermStats, MilestoneRecord, MemoryModule, MemoryModuleType, MemoryStoreView, OwnerHeldCategory
│   ├── view/                             // Доменные суб-фасады: BodyControl, MotorControl, WorldControl, BagControl, SocialControl, MindControl, OrderControl
│   ├── pathing/                          // CellType, MoveStep, MovementRule, PathCapabilities, PathResult, PathStepStatus, TerrainView
│   ├── tactical/                         // TacticalAdvisor, TacticalContext, TacticalPlan, CompanionReflex
│   ├── skill/                            // SkillModifierQuery (Этап 7 seam; SkillDefinition/SkillEffect — Этап 7)
│   ├── task/                             // CompanionTaskDefinition, TaskParamSpec, TaskInstance
│   ├── request/                          // CompanionRequestHandler, RequestContext, RequestInstance, RequestResult, ActiveRequest
│   ├── dialogue/                         // (Этап 8) DialogueProvider, DialogueContext, DialogueResponse, ActionIntent
│   └── appearance/                       // GenderProfile, VoicePack, VoiceEvent, SkinModelType, SkinRef, SkinSource
├── core/                                 // Ядро, сущность, персистентность, сервисы мира и навигации
│   ├── SoulMateCoreAddon.java            // Встроенная регистрация всех фич через публичный SoulMateRegistries
│   ├── audio/                            // CompanionVoiceService, CustomVoicePackLoader, SoulMateSounds
│   ├── brain/                            // CompanionBrain (6-слойный оркестратор + фазовый сдвиг), BodyLanguageController, OwnerBehaviorTracker, GazeController
│   ├── entity/                           // CompanionEntity (Thin Entity + NBT + SynchedEntityData ownerUuid & ExpressionState), CompanionEntityView, CompanionSubViews, SoulMateEntities
│   ├── state/                            // WorldCompanionManager (SavedData + gen-ID + STATE_ALIVE/RESPAWNING/DISMISSED + taskQueues), CompanionRecord, CompanionItemsSnapshot
│   ├── component/                        // ProfileComponent, MindStateComponent, VitalsComponent, BrainMemoryCodecs (Memory v2 DFU), InventoryComponent, CompanionInventoryContainer (27-слот -> 32-слот в Этапе 6), ItemPolicy (+ ChestCategory + Gift защита), TaskQueueComponent, RequestQueueComponent
│   ├── mechanics/                        // Pluggable CompanionMechanic: HungerMechanic, AutoArmorMechanic
│   ├── pathing/                          // CompanionNavigationService, GlobalPathingBudget (2.5ms/tick), CompanionSwimController, AStarPathExecutor, MinecraftTerrainView, TravelStepHandler, DoorGateStepHandler, TerrainActionStepHandler, ScaffoldTracker, PathDebugRenderer
│   ├── skin/                             // ServerSkinStorage (async + квоты), SkinValidator (ImageReader anti-PNG-bomb)
│   ├── world/                            // WorldPerceptionService, WorldInteractionService (3D A* бой + лук/арбалет), WorldBaseAndVehicleService, WorldChestToolService (Mini-GOAP + возврат инструмента), WorldPermissionService (mobGriefing/spawn/PlayerBlockBreakEvents), WorldSituationSampler, ReflexPerceptionService, DeathLootProtectionTracker, LivestockEnclosureDetector, TerrainSafetyHelper
│   └── util/                             // BudgetedBlockScanner, BuildingStructureGuard, TreeStructureClassifier, ServerTaskScheduler, SoulMateTags
├── ai/                                   // Гибридный Когнитивный Мозг v2.5 (Memory v2): BT + Utility AI + 3D A* + тактики + рефлексы
│   ├── mind/                             // EpisodicMemory, Dimension-Aware SpatialMemory, LongTermMemory, MemoryStore, WaypointMemory, BrainEventBus, UtilityDirector, UtilityBranchNode, pattern/PatternBuilder, impulse/ (12 UtilityImpulse)
│   ├── pathing/                          // AStarPathfinder (NodeMinHeap + placedBlocks + Best-Partial-Path), DynamicPathPenalties, TerrainAnalyzer, PathCosts, rules/ (5 MovementRule + Water Plunge)
│   ├── tactical/                         // GatherScaffoldBlocksAdvisor, GatherScaffoldActionNode, PersonalSpaceSolver, ThreatEvaluator
│   ├── reflex/                           // ExtinguishFireReflex, YieldToBuilderReflex, EscapeEnclosureReflex
│   ├── bt/
│   │   ├── engine/                       // BehaviorTreeRunner (LOD + staggering + wakeUp + delta-time), Blackboard, BtDebugger
│   │   ├── composite/                    // SelectorNode, SequenceNode, ParallelNode, PrioritySelectorNode
│   │   ├── decorator/                    // CooldownNode, TimeoutNode
│   │   ├── leaf/                         // ActiveRequestBranchNode, ActiveTaskBranchNode, ReflexBranchNode, SurvivalNode, MoveToPosNode, BreakBlockNode, CollectDropsNode, CoverOwnerNode, DepositOrOfferItemsNode, FollowOwnerNode, FrontierExploreHelper, GiveRequestedItemNode, IdleLookAroundNode, ReturnToOwnerNode
│   │   └── RootCompanionTreeFactory.java // Динамическая сборка главного дерева из BehaviorBranchRegistry
│   └── sensor/                           // CompanionMemoryKeys, OwnerSensor, SituationSensor
├── registry/                             // 14 центральных реестров + SoulMateRegistriesImpl (с freeze())
├── feature/                              // Изолированные реализации фич
│   ├── tasks/                            // ChopWoodTask, FindFoodTask, MineBlocksTask
│   ├── requests/                         // AskForItemRequest, AskForHelpRequest, AskToGatherRequest
│   └── (Этапы 7–8) skills/, dialogue/    // Data-driven навыки и чат/LLM
├── network/                              // 15 payloads C2S/S2C + SoulMateNetworking (PROTOCOL_VERSION = 4) + PacketRateLimiter
├── config/                               // SoulMateConfig (config/soulmate.json)
├── command/                              // CompanionCommands (/companion debug, recall, menu, stance, pathdebug, voices, dismiss, summon, ask)
└── compat/gender/                        // WildfireGenderCompat, FemaleGenderCompatConfig

src/client/java/com/soulmate/client/      // Строго клиентский код (splitEnvironmentSourceSets())
├── SoulMateClientMod.java
├── audio/                                // CustomVoiceAudioPlayer
├── compat/gender/                        // WildfireGenderBridge (zero-compile-dep MethodHandle мост к FGM 5.0.0+)
├── network/                              // SoulMateClientNetworking
├── render/                               // CompanionEntityRenderer, CompanionModel, CompanionRenderState, CompanionVisualLayerRegistry, layers/{BuiltinFemaleChestLayer, FemaleGenderCompatLayer}
├── skin/                                 // AsyncSkinManager (кэш DynamicTexture по SHA-256, 10s TTL)
└── screen/                               // OnboardingScreen, FemaleGenderCompatScreen, CompanionMenuScreen (в Этапе 6 -> модульный хост вкладок + EquipmentScreen)

src/gametest/java/com/soulmate/gametest/  // Модульный живой ClientGameTest (MC 26.3)
├── Stage1ClientGameTest.java
├── GameTestSupport.java
├── OrdersAndRequestsScenarios.java
├── NavigationAndSwimmingScenarios.java
└── BrainV2AndCombatScenarios.java
```

---

## 3. Приоритетная структура главного BT (`RootCompanionTreeFactory`)

Главное дерево собирается динамически из `BehaviorBranchRegistry` в `PrioritySelectorNode`, отсортированный по числовому приоритету. Верхние ветки могут прерывать нижние при появлении критического события с обязательным вызовом `onPause()` / `onStop()` у прерванного узла. Интервалы `80..500` оставляют место для сторонних аддонов:

| Приоритет | Ветка | Назначение |
|---:|---|---|
| **80** | Проактивные рефлексы (`ReflexBranchNode`) | Мгновенные рефлексы из `ReflexRegistry` (`ExtinguishFireReflex`, `YieldToBuilderReflex`, `EscapeEnclosureReflex`). |
| **100** | Самосохранение (`SurvivalNode`) | Уклонение от лавы/утопления, поедание еды при низком HP, безопасный телепорт/возврат к игроку (с защитой `STAY`/элитр/`SPECTATOR`). |
| **200** | Срочный запрос (`ActiveRequestBranchNode`) | Обработка активного запроса «Попросить» (подойти, передать предмет, прикрыть). |
| **300** | Активный приказ (`ActiveTaskBranchNode`) | Динамически запускает BT-поддерево из `CompanionTaskRegistry.buildSubtree(activeTask)` с поддержкой паузы/возобновления. |
| **400** | Когнитивная автономия (`UtilityBranchNode`) | `UtilityDirector` оценивает все импульсы из `UtilityImpulseRegistry` (`0.0..1.0` + гистерезис + `minCommit` + кулдауны). |

---

## 4. Жизненный цикл Друга и краевые случаи (Lifecycle & Edge Cases)

1. **Привязка, анти-дюп и отказ (`WorldCompanionManager`):**
   - Хранит в `SavedData` запись `CompanionRecord` на `Player UUID`: `companionUuid`, `generation`, последнее `GlobalPos`, `stayAnchor`, резервные копии профиля, `CompanionItemsSnapshot` (рюкзак + 6 слотов экипировки), `mindState`, `vitals`, `stance`, `personality`, `spatialMemory`, `longTermMemory`, `memoryModules`, `taskQueues`, и статус (`ALIVE`, `RESPAWNING`, `DISMISSED`).
   - Игрок может отказаться от Друга (`DismissCompanionC2SPayload` / `/companion dismiss`) или призвать его позже (`/companion summon`); сервер может отключить автоспавн через `autoSpawnOnJoin = false`.
2. **Смена измерения (Overworld ↔ Nether ↔ End):**
   - При переходе игрока Друг переносится вслед за ним (если не в режиме `STAY` и не `DISMISSED`). *(Требует хотфикса #6 из раздела 7 для случая `record == null` при `autoSpawnOnJoin = false`.)*
3. **Смерть Друга (по умолчанию — не перманентная):**
   - Профиль, память, навыки и инвентарь (`CompanionItemsSnapshot`) сохраняются в `WorldCompanionManager`, Друг возрождается рядом с игроком после кулдауна. *(Требует хотфикса #7 для очистки фатального приказа при смерти.)*
4. **Перезаход в мир и персистентность задач:**
   - Профиль, память, инвентарь и `TaskQueueComponent.Snapshot` персистентны через DFU `Codec` в `CompanionEntity` и `WorldCompanionManager`. `RequestQueueComponent` эфемерен.
5. **Хранение и синхронизация скинов (`AsyncSkinManager` + `ServerSkinStorage`):**
   - Пользовательские PNG проверяются на PNG-бомбы через `ImageReader` до декодирования (`SkinValidator`), пережимаются в `64×64` (≤ 24 КБ), асинхронно сохраняются по SHA-256 (`<world>/soulmate/skins/`) с дисковыми квотами и рассылаются `PlayerLookup.tracking(companion)` + владельцу.
6. **Женская модель и броня:**
   - `BuiltinFemaleChestLayer` берёт UV со скина, скрывается под нагрудником; при установленном Wildfire's Female Gender Mod 5.0.0+ автоматически уступает `FemaleGenderCompatLayer` (через `MethodHandle` без compile-time зависимости).

---

## 5. Платформенные особенности Minecraft 26.3 Fabric (Java 25)

1. **Java 25 и необфусцированный Minecraft (26.1+):**
   - Поставляется без обфускации с официальными именами Mojang; **нет блока `mappings`**, используются стандартные `implementation` / `compileOnly` и задача `jar`.
2. **Namespace-ID:** `net.minecraft.resources.Identifier` (`Identifier.fromNamespaceAndPath`).
3. **Задержка `JOIN` на 26.3:** спавн/проверка Друга и отправка `OpenOnboardingS2CPayload` откладываются на `10` тиков через `ServerTaskScheduler`.
4. **Сетевые лимиты:** C2S `CustomPacketPayload` ≤ 32 КБ (`32767` байт); пакеты скинов ограничены ≤ 24 КБ.
5. **Звуки:** только **mono `.ogg`** для корректного 3D-позиционирования и затухания.

---

## 6. Живые таблицы реестров, ключей Blackboard и сети

### Зафиксированные версии (подтверждено 2026-12-13)
- Minecraft: `26.3` (unobfuscated, Mojang names)
- Fabric Loader: `0.20.1`
- Fabric API: `0.169.0+26.3`
- Fabric Loom: `1.19.7` (`net.fabricmc.fabric-loom`, `splitEnvironmentSourceSets()`)
- Gradle Wrapper: `9.8.2`
- Java Toolchain: `Java 25` (`OpenJDK 25`)
- Сетевой протокол: `PROTOCOL_VERSION = 4`
- Автотесты: `113` JUnit 5 тестов (17 наборов, `.\gradlew.bat test` — PASS) + модульный `ClientGameTest`.

### Ключи `Blackboard` (`CompanionMemoryKeys`)
- `soulmate:owner_present` (`Boolean`, TTL 20t) — онлайн ли владелец и в том же измерении (`OwnerSensor`).
- `soulmate:owner_distance_sq` (`Double`, TTL 20t) — квадрат расстояния до владельца (`OwnerSensor`).
- `soulmate:owner_pos` (`String`, TTL 20t) — координаты владельца (`OwnerSensor`).
- `soulmate:companion_pos` (`String`, TTL 20t) — координаты Друга (`OwnerSensor`).
- `soulmate:task_target_pos` (`BlockPos3i`) — текущая целевая позиция блока/ресурса.
- `soulmate:task_chest_pos` (`BlockPos3i`) — позиция сундука базы для физического Mini-GOAP.
- `soulmate:task_progress_count` (`Integer`) — счётчик прогресса активного приказа.

### Зарегистрированные точки расширения (14 common-реестров + 1 client-реестр)
- **Fabric entrypoint `"soulmate_addon"`** → `com.soulmate.api.SoulMateAddon` (встроенный `SoulMateCoreAddon`).
- **`BehaviorBranchRegistry` (5):** `soulmate:reflex` (80), `soulmate:survival` (100), `soulmate:active_request` (200), `soulmate:active_task` (300), `soulmate:utility_autonomy` (400).
- **`SensorRegistry` (2):** `soulmate:owner_sensor` (4t), `soulmate:situation_sensor` (10t).
- **`UtilityImpulseRegistry` (12):** `protect_owner`, `eat_when_hungry`, `sleep_nearby`, `ride_vehicle`, `social_greeting`, `care_for_owner`, `deposit_base_chest`, `shelter_from_rain`, `curiosity`, `follow_owner`, `stay_near_anchor`, `ambient_idle`.
- **`ReflexRegistry` (3):** `extinguish_fire`, `yield_to_builder`, `escape_enclosure`.
- **`TacticalAdvisorRegistry` (1):** `gather_scaffold_blocks`.
- **`MovementRuleRegistry` (5):** `walk_and_diagonal`, `vertical_parkour`, `fluid_and_climb`, `door_and_gate`, `terrain_modify`.
- **`CompanionMechanicRegistry` (2):** `soulmate:hunger`, `soulmate:auto_armor`.
- **`MemoryModuleRegistry` (1):** `soulmate:waypoints` (`WaypointMemory.TYPE`).
- **`ReactionRuleRegistry` (0):** движок подключён, встроенные правила добавляются на Этапе 5.
- **`CompanionTaskRegistry` (3):** `soulmate:chop_wood`, `soulmate:find_food`, `soulmate:mine_blocks`.
- **`RequestHandlerRegistry` (3):** `soulmate:ask_for_item`, `soulmate:ask_for_help`, `soulmate:ask_to_gather`.
- **`GenderProfileRegistry` (2):** `soulmate:male` (WIDE), `soulmate:female` (SLIM, `femaleModel=true`).
- **`VoicePackRegistry` (2+):** `soulmate:voice_male_default`, `soulmate:voice_female_default` + пользовательские паки из `config/soulmate/voices/<pack_id>/`.
- **`SkinSourceRegistry` (3):** `soulmate:preset`, `soulmate:file` (PNG ≤ 24 КБ по SHA-256), `soulmate:player`.
- **Клиентский `CompanionVisualLayerRegistry` (2):** `soulmate:builtin_female_chest` + условный `soulmate:wildfire_gender_compat`.
- **Датапак-теги:** `#soulmate:companion_edible`, `#soulmate:companion_forbidden_food`, `#soulmate:path_breakable`, `#soulmate:mine_denylist`.
- **Сетевые пакеты (`PROTOCOL_VERSION = 4`, 6 S2C + 9 C2S):**
  - *S2C:* `open_onboarding`, `open_menu`, `profile_sync`, `skin_data`, `skin_request_status`, `play_voice`.
  - *C2S:* `save_profile`, `upload_skin`, `request_skin`, `issue_task`, `cancel_task`, `submit_request`, `open_inventory`, `set_stance`, `dismiss_companion`.

---

## 7. Аудит текущего состояния и критичные/высокие баги (на `6c820db`)

### 7.1 Матрица готовности подсистем

| Подсистема | Статус | Реальное состояние на `6c820db` |
|---|---|---|
| **BT Engine, Thin Entity, `WorldCompanionManager`** | **Выполнено (95%)** | Работают gen-ID анти-дюп, `onPause`/`onStop`, `CompanionItemsSnapshot`. Остались баги #6 и #7. |
| **3D A* + Плавание + Двери/Леса + Бюджет** | **Выполнено (98%)** | Работают `GlobalPathingBudget`, heatmap, threat zones, water plunge. Нет `UseBlockCallback` (#2). |
| **Онбординг, Скины, Голоса, FGM 5.0.0+** | **Выполнено (92%)** | Работают `SkinValidator`, `ServerSkinStorage`, FGM `MethodHandle`. Остались баги #5, #8, #9. |
| **Приказы (Этап 3) и Просьбы (Этап 4)** | **Выполнено (95%)** | 3 приказа, возврат инструмента Mini-GOAP, разведка, 3 просьбы. Остались баги #1 и #11. |
| **Мозг v2.1–v2.5 (Импульсы, Рефлексы, Механики)** | **Частично (85%)** | 12 импульсов, 3 рефлекса, голод/автоброня работают. В `ReactionRuleRegistry` 0 правил (#4). |
| **Память v2 (`MemoryStore`, `LongTerm`, `Waypoint`)** | **Частично (60%)** | Кодеки и версионирование готовы, но `WaypointMemory`, `favoredFoodId`, `soulmate_gift` не доподключены + баги `MemoryStore` (#3, #4). |
| **Интерфейс и контейнер инвентаря** | **Частично (45%)** | 2 захардкоженные вкладки (`Orders`, `Ask`) + 27-слотовый `ChestMenu` без доступа к 5 слотам брони/offhand (#10, #11). |
| **Ветка навыков (`SkillRegistry`)** | **Запланировано (10%)** | Есть только `SkillModifierQuery.IDENTITY` и неиспользуемое поле `requiredSkills`. |
| **Чат / ИИ / `IntentBridge`** | **Запланировано (5%)** | Есть только строковый хелпер `CompanionBrain.describeStateForDialogue()`. |
| **Процедурные анимации (Clean-Room)** | **Запланировано (15%)** | `ExpressionState` синхронизируется по сети, но ещё не управляет анимацией конечностей в `CompanionModel`. |
| **Addon API (`com.soulmate.api.*`)** | **Частично (70%)** | Чистые импорты и dogfooding, но 26 `@Deprecated` методов, write-only реестры, нет pre/cancellable событий и client addon SPI (#12). |

### 7.2 Подтверждённые открытые баги (приоритет к исправлению на Этапе 5)

1. **[HIGH] Бесконечный цикл подхода к защищённому дропу (`WorldPerceptionService:65-78, 112-122` vs `WorldInteractionService:108`):** `pickupNearbyItems` фильтрует чужой/посмертный/воронковый дроп через `isSafeForPassivePickup`, а сенсоры `findNearestCollectibleDrop` и `findSafeFoodTarget` — нет. В результате `FindFoodTask` и `CollectDropsNode` циклически подходят к запрещённому предмету и зависают на 30с.
2. **[HIGH] Обход приватов при взаимодействии с блоками (`WorldPermissionService:70-80`, `DoorGateStepHandler:147-240`):** `UseBlockCallback` отсутствует в кодовой базе (несмотря на запись в `STATUS.md`). Двери/калитки/кнопки/рычаги проверяют только `mayInteract` и spawn protection, обходя Fabric-моды приватов.
3. **[HIGH] Слепота и утечка ленивых модулей в `MemoryStore` (`MemoryStore:153-169, 175-214`):** `compactSummary()` обходит только `entries` (после перезахода ленивый `WaypointMemory` не виден в `/companion debug` и диалогах), а `encodeAll(forRespawn=true)` безусловно копирует `preservedRawData`, игнорируя `persistAcrossRespawn = false`.
4. **[HIGH] Неподключённые фичи Memory v2:** `WaypointMemory` не имеет ни одного прод-писателя/читателя; `LongTermMemory.favoredFoodId` только пишется (раз в 100 тиков при длительности еды 32 тика — теряется ~70% приёмов пищи) и нигде не читается; тег `soulmate_gift` проверяется в `ItemPolicy`, но нигде не выставляется; `ReactionRuleRegistry` пуст (0 правил).
5. **[HIGH] Гонка `UploadSkinC2SPayload` vs `SaveProfileC2SPayload` (`OnboardingScreen:304-314`, `SoulMateNetworking:61-119`, `AsyncSkinManager:54,100-106`):** профиль рассылается синхронно раньше завершения асинхронной записи PNG на диск → клиенты получают `STATUS_NOT_FOUND` и блокируют скин в 30-секундном бэкоффе.
6. **[HIGH] Смена измерения и `SaveProfile` обходят `autoSpawnOnJoin = false` (`WorldCompanionManager:370-375, 531-546`):** при `record == null` переход в Незер/Энд вызывает `recallCompanion` → `spawnNewGeneration` и принудительно спавнит Друга.
7. **[HIGH] Воскрешение отменённого/фатального `TaskQueue` (`CompanionEntity:324-341`, `WorldCompanionManager:503-529`):** `cancelOrders` не сбрасывает `WorldCompanionManager.taskQueues`, а `onCompanionDied` оставляет старую задачу активной при возрождении.
8. **[MEDIUM-HIGH] Дыры сетевого протокола (`SoulMateNetworking:155-235, 277-288`, `PlayCompanionVoiceS2CPayload`):** 6 C2S-хендлеров молча дропают пакет при несовпадении версии вместо `checkProtocolVersion`; `PlayCompanionVoiceS2CPayload` не имеет `protocolVersion` и не проверяет `canSend`; `broadcastProfileSync` шлёт всем `level.players()` вместо `PlayerLookup.tracking(companion)` (+ владелец).
9. **[MEDIUM-HIGH] Гонка мутации `VoicePackRegistry` после `freeze()` (`VoicePackRegistry:13`, `OnboardingScreen:248-255`, `CompanionCommands:369-383`):** несинхронизированная `LinkedHashMap` изменяется в рантайме.
10. **[HIGH] Недоступны 5 слотов экипировки + тяжёлая сериализация на каждый клик (`CompanionInventoryContainer:16-117`):** видны только `MAINHAND` и рюкзак (броню и щит нельзя снять/увидеть); каждый `setChanged()` на главном потоке перекодирует 32 `ItemStack` и весь `MemoryStore` в JSON.
11. **[MEDIUM-HIGH] Дефекты `CompanionMenuScreen` (`CompanionMenuScreen:21-22, 130, 164-167, 238-252, 300-304`):** дубль импорта `Identifier`; `rebuildWidgets()` сбрасывает введённый текст в `EditBox`; ≥ 3 параметра перекрывают нижнюю панель; `requiredSkills` не проверяются; `openInventory` молча ничего не делает на дистанции > 10 блоков; статы в шапке статичны.
12. **[MEDIUM-HIGH] Техдолг `api/`:** 26 `@Deprecated` методов в `CompanionView` (часть всё ещё вызывается из ядра), write-only `SoulMateRegistries`, отсутствие `try/catch` и cancellable pre-хуков в `SoulMateEvents`, отсутствие клиентского entrypoint `soulmate_client_addon`.

---

## 8. Архитектура следующих этапов (Этапы 5–10, Open-Closed / Registry-First)

Порядок этапов выстроен так, чтобы минимизировать переделки: сначала закрываются баги и достраивается **Память v3** (данные для UI и ИИ), затем строится **Модульный UI** (чтобы Навыки и Чат сразу подключались как вкладки без временных экранов), затем **Навыки**, **Чат/ИИ**, **Анимации** и финальное **Допиливание Addon API v1.0**.

### Этап 5: Хотфиксы аудита и Память Друга v3 (Когнитивное завершение)
> **Инвариант расширяемости:** любой новый тип памяти или правило консолидации подключается через `MemoryModuleRegistry` + `MemoryConsolidatorRegistry` без изменения `CompanionEntity`, `CompanionRecord` или `BrainMemoryCodecs`.

1. **Закрытие всех P0/P1 багов раздела 7.2** (#1–#9): фильтрация `isSafeForPassivePickup` в `WorldPerceptionService`, `UseBlockCallback` в `WorldPermissionService`, ack-последовательность загрузки скина, охрана `autoSpawnOnJoin` при смене измерения, синхронная очистка `TaskQueue` при отмене/смерти, `PlayerLookup.tracking` в `broadcastProfileSync`, единый `checkProtocolVersion`, потокобезопасный `VoicePackRegistry`.
2. **Умный `MemoryStore` (грязный кэш + ленивая гидратация):**
   - Исправление `encodeAll(forRespawn)` для неактивированных модулей в `preservedRawData`.
   - Помодульный флаг `dirty` + кэш сериализованного JSON в `MemoryStore.Entry` (`O(1)` на тике синхронизации без изменений).
   - Ленивая гидратация зарегистрированных модулей при вызове `compactSummary()` и `MemoryQueryFacade`.
3. **Расширенный SPI `MemoryModule` (`com.soulmate.api.mind.*`):**
   - Default-методы: `onBrainEvent(BrainEvent, WorldSituation)`, `onConsolidate(MemoryConsolidationContext, long gameTime)`, `exportFacts(MemoryFactQuery) -> List<MemoryFact>`.
   - Новый реестр **`MemoryConsolidatorRegistry`** (`SoulMateRegistries#registerMemoryConsolidator`): конвейер консолидации памяти запускается раз в `200` тиков и на граничных событиях (сон, завершение приказа, гибель) — превращает кратковременный опыт (`EpisodicMemory`, `OwnerBehaviorTracker`, `SpatialMemory`) в долговременные знания.
4. **Что дополняем поверх уже реализованного (4 подключаемых модуля + фасад):**
   - **`WaypointMemory` v2 + `WaypointGraphRouter`:** авто-регистрация ориентиров (дом, кровать, портал, богатые жилы) через `LandmarkConsolidator` + `/companion waypoint set|remove|list|goto <name>` + закрепление из UI. Хранит разреженный граф рёбер `Edge(from, to, cost, reliability)` внутри измерения; для дальних целей (`> 32` блоков или при `PARTIAL` от A*) строит цепочку сегментов через микро-Дейкстру (≤ 16 узлов) поверх 3D A*.
   - **`OwnerPreferenceMemory` (`soulmate:owner_preferences`):** скользящие веса стиля игрока (`MINER/BUILDER/FARMER/EXPLORER/COMBATANT`), топ-5 любимых блюд с персистентными счётчиками (фиксация по событию доедания/10-тиковому сэмплеру; реально читается `CareForOwnerImpulse`, `AskForItemRequest`, `FindFoodTask`), предпочтительная стойка и часто отменяемые цели.
   - **`RelationshipMemory` (`soulmate:relationship`):** уровни близости (`STRANGER → PARTNER → BEST_FRIEND → SOULMATE`), реестр личных подарков (авто-метка `soulmate_gift` при передаче/экипировке от владельца + защита от разгрузки и предупреждение о поломке `< 15%`), совместные ритуалы и баланс благодарности.
   - **`SemanticFactMemory` (`soulmate:semantic_facts`):** до 48 структурированных фактов (`subject/key → value + tags + salience`) для детерминированной выборки top-K в журнале UI (Этап 6) и контексте ИИ-диалогов (Этап 8).
   - **`MemoryQueryFacade` (`companion.mind().query()`) + 5 встроенных `ReactionRule`:** единая точка чтения памяти для BT, UI и диалогов; 5 dogfood-правил микро-реакций в `SoulMateCoreAddon` (дождь, низкое HP владельца, новая веха, подарок, опасная зона).

### Этап 6: Полный модульный интерфейс и 32-слотовый контейнер экипировки
> **Инвариант расширяемости:** `CompanionMenuScreen` становится тонким хостом вкладок. Будущие этапы (Навыки, Чат) и сторонние аддоны добавляют вкладки, синхронизируемые серверные секции и HUD-виджеты исключительно через реестры без правки кода `CompanionMenuScreen`.

1. **Расширяемая live-синхронизация Сервер → Клиент (`CompanionDataSectionRegistry`):**
   - Общий реестр `SoulMateRegistries#registerUiSection(CompanionUiSectionType<T>)` (`id`, `StreamCodec`, `extractor`).
   - Пакет `CompanionMenuSyncS2CPayload` (заголовок + `Map<Identifier, byte[]>` секций) отправляется при открытии и обновляется каждые `10` тиков (или по dirty-флагу) для игроков в `OpenMenuSessionTracker` (закрытие через `CloseCompanionMenuC2SPayload` / disconnect).
2. **Клиентские UI-реестры (`com.soulmate.api.client.ui.*`):**
   - **`CompanionUiTabRegistry`:** `CompanionUiTab(id, order, title, icon, visiblePredicate, controllerFactory)`. `CompanionTabController` сохраняет черновики форм (`Map<String, String>`) при ресайзе, скролле и смене стойки.
   - **`CompanionHudWidgetRegistry`:** подключаемые компактные HUD-карточки (встроенная карточка: имя Друга, HP/Голод, стойка, прогресс задачи `4/6`, вкл/выкл по хоткею/конфигу).
   - **`CompanionOverlayRegistry`:** быстрое радиальное меню по удержанию клавиши (Стойка / Позвать / Отмена / Любимый приказ).
3. **Единая дизайн-система (`SoulMateTheme`, `ScrollListWidget`, `ParamFormWidget`):**
   - Единые цвета/отступы/тултипы, скроллируемая форма `ParamFormWidget` (исключает перекрытие кнопок при `3..N` параметрах).
4. **Полноценный 32-слотовый `CompanionEquipmentMenu` (`AbstractContainerMenu`):**
   - Заменяет 27-слотовый `ChestMenu`: все **6 слотов экипировки** (`HEAD`, `CHEST`, `LEGS`, `FEET`, `MAINHAND`, `OFFHAND` с иконками и валидацией брони) + **26 слотов рюкзака** + переключатель **«Личный подарок» (`soulmate_gift`)** + живой 3D-рендер Друга.
   - Синхронизация с `WorldCompanionManager` выполняется по dirty-флагу/при закрытии меню, а не на каждый клик.
5. **5 встроенных вкладок (+ готовые швы для Этапов 7 и 8):**
   - `soulmate:overview` (3D-модель, виталы/настроение/доверие/характер, быстрая стойка, кнопка «Экипировка и сумка» с индикатором дистанции ≤ 10 бл.),
   - `soulmate:orders` (поиск, скроллируемые параметры, живая очередь задач, бейджи требований навыков),
   - `soulmate:requests` (список просьб + 1-клик принятие предложенного приказа),
   - `soulmate:journal` (вехи, статистика, путевые точки `goto`/удалить, сундуки/опасности, отношения и предпочтения из Этапа 5),
   - `soulmate:appearance` (профиль, пол/FGM, голоса, **ack-синхронизированная** загрузка скина).

### Этап 7: Data-Driven Ветка навыков (`SkillRegistry`)
> **Инвариант расширяемости:** новые ветки и узлы добавляются через JSON-датапаки `data/<namespace>/soulmate/skills/`, а новые эффекты — через `SkillEffectRegistry` без правки `SkillComponent` или UI.

- `SkillEventBus` (совместный XP от действий игрока и Друга), `SkillRegistry` + `SkillEffectRegistry`, `SkillComponent` (персистентность + синхронизация через `SkillUiSection`), реальное подключение `SkillModifierQuery` в BT/навигации/добыче, проверка `requiredSkills` через `BEFORE_TASK_START`, и вкладка **`SkillsUiTab`** (регистрируется в `CompanionUiTabRegistry` из Этапа 6 без правки `CompanionMenuScreen`).

### Этап 8: Чат, легковесный ИИ и `IntentBridge`
> **Инвариант расширяемости:** новые LLM-провайдеры подключаются через `DialogueProviderRegistry`, а новые инструменты ИИ автоматически генерируются из `CompanionTaskRegistry` и `RequestHandlerRegistry`.

- Асинхронный `DialogueService` (daemon-пул, таймауты, rate-limit, чистый shutdown), `LocalLlmProvider` / `OpenAiCompatProvider` / `OfflineFallbackProvider`, устойчивый `IntentBridge` с JUnit-тестами, потребление `MemoryQueryFacade` (Этап 5) и открытых навыков (Этап 7) в `DialogueContext`, ввод через `@<Имя>`, `/sm` и вкладку **`ChatUiTab`** (регистрируется в `CompanionUiTabRegistry` из Этапа 6).

### Этап 9: Встроенный движок плавных анимаций (Clean-Room)
> **Инвариант расширяемости:** новые клипы поз/жестов и процедурные слои подключаются через `CompanionAnimationClipRegistry` и опциональные JSON-клипы ресурс-паков без переписывания `CompanionModel`.

- Процедурная база в `CompanionModel` (дыхание, наклон при разгоне/поворотах, прыжок/приземление, переходы *стойка ↔ ходьба ↔ присед ↔ плавание*, замахи), слой поз и эмоций из `ExpressionState`/`Gesture`/`Posture`, 100% совместимость с `BuiltinFemaleChestLayer` и `FemaleGenderCompatLayer`.

### Этап 10: Полное допиливание Addon API v1.0, профилирование и финализация
> **Инвариант расширяемости:** строгая compile-time и runtime граница `com.soulmate.api.**` (проверяется автоматически в CI) + единая версионированная точка входа для common и client аддонов.

1. **Очистка `CompanionView`:** перевод всех внутренних вызовов на суб-фасады (`body/motor/world/bag/social/mind/orders/skills`), удаление 26 `@Deprecated` методов, zero-allocation `NOOP`-синглтоны.
2. **Читаемые реестры и версионирование (`SoulMateApi` + `SoulMateApiVersion`):**
   - Read-only `RegistryView<T>` (`get(id)`, `all()`, `contains(id)`) поверх всех реестров через `SoulMateApi.registries()`.
   - `SoulMateApiVersion(1, 0, 0)` для проверки совместимости аддонов при старте.
3. **Клиентский entrypoint аддонов (`"soulmate_client_addon"` → `com.soulmate.api.client.SoulMateClientAddon`):**
   - В `src/client/java/com/soulmate/api/client/*` (строго в рамках `splitEnvironmentSourceSets()`).
   - `SoulMateClientRegistries`: `registerUiTab`, `registerHudWidget`, `registerOverlay`, `registerVisualLayer`, `registerAnimationClip` (с `freeze()` после загрузки клиентских аддонов).
4. **Безопасные Pre/Post события `SoulMateEvents` v2:**
   - Изоляция `try/catch` с логированием проблемного аддона на каждом диспетчере.
   - Cancellable pre-хуки (`EventResult.allow() / deny(Component)`): `BEFORE_TASK_START`, `BEFORE_REQUEST_EVALUATE`, `BEFORE_DIALOGUE_TURN`, а также lifecycle-события `COMPANION_DISMISSED`, `COMPANION_SUMMONED`, `COMPANION_RESPAWNED`, `STANCE_CHANGED`, `MEMORY_MILESTONE_RECORDED`, `SKILL_XP_GAINING`, `SKILL_UNLOCKED`, `AFTER_DIALOGUE_TURN`.
5. **Data-driven reloaders, публикация и контрактные тесты:**
   - `ResourceManagerHelper` JSON-перезагрузка из `data/<ns>/soulmate/{skills,personalities,dialogue}/`.
   - Gradle-задача `CheckApiIsolationTask` (валит сборку при любом импорте внутренних пакетов из `api/**`).
   - Настроенный `maven-publish` (`soulmate` + `sourcesJar`) и эталонный тестовый `SampleAddon`, покрывающий все common и client SPI.
   - Профилирование MSPT/TPS (10–20 Друзей), полная регрессия `ClientGameTest`, актуализация `EXTENDING.md` и `README.md`, проверка `LICENSE` и метаданных `fabric.mod.json`.
