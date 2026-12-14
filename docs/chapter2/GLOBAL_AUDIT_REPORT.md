# Глобальный аудит SoulMate (Глава 1 → Глава 2) и спецификация `SoulMateConfig` v2

**Дата аудита:** 2026-12-14  
**База:** Minecraft 26.3 Fabric, Java 25, Loom 1.19.7, Addon API v1.0 (`150` JUnit 5 тестов PASS, `checkApiIsolation` PASS).

---

## 1. Выявленные баги и скрытые дефекты (Приоритезированный список)

### Критические и высокие (P1)
1. **Конфликт 3D-куклы в GUI с мировым `CompanionAnimState` (`Client Render/Animation Thrashing`)**
   - **Где:** `CompanionAnimState.java`, `CompanionModelAnimator.java`, `CompanionEntityRenderer.java`, `CompanionClientResolver.java`.
   - **Причина:** Кэш `CompanionAnimState.BY_ENTITY_ID` индексируется только по `entity.getId()`. При открытом `CompanionMenuScreen` / `CompanionEquipmentScreen` 3D-кукла рендерит ту же живую сущность повторно на каждом кадре с `partialTick = 1.0f` и временно крутит `yBodyRot` за курсором. Мировой и GUI проходы поочерёдно перезаписывают одно и то же состояние: `ageInTicks` прыгает назад, `turnBank` бьёт в `±1.0`, а демпфирование и жесты ускоряются в 2–4×.
   - **Фикс (Этап 11):** Ввести `ThreadLocal<Boolean> IN_GUI_DOLL_PASS` вокруг `renderCompanionDoll`, выставлять `state.guiDollPass = true`, разделять ключ `CompanionAnimState` (`guiDollPass ? -(id + 100_000) : id`) и обнулять `horizontalSpeed`/`turnBank` в GUI-проходе.

2. **Сломанная дальняя навигация `WaypointGoto` (> 8–18 блоков, `y + 1`, нет прерывания приказов)**
   - **Где:** `StayNearAnchorImpulse.java`, `SoulMateNetworking.java`, `IntentBridge.java`, `CompanionCommands.java`.
   - **Причина:** Все 3 точки входа вызывают только `applyStance(STAY, wp.pos())` без отмены активных приказов (Priority 200/300 голодают `StayNearAnchorImpulse` с Priority 400); при дистанции `<= 8` блоков импульс возвращает `NONE`; плоский таймаут `120t` (6 сек) обрывает любой маршрут `> ~18` блоков; цель берётся как `anchor.y() + 1` вместо `anchor.y()`.
   - **Фикс (Этап 11):** Единый метод `companion.gotoWaypoint(Waypoint)` с отменой активных задач, флагом `pendingAnchorArrival` (доход до `<= 2.0` блоков), `btRunner().wakeUp()`, целью `anchor.y()` и прогресс-детектором застревания (`40t` без сокращения дистанции) вместо жёсткого `120t` таймаута.

3. **Потеря подарков и ритуалов в `RelationshipMemory` при `gratitude == 100.0f`**
   - **Где:** `RelationshipMemory.java`, `MemoryStore.java`.
   - **Причина:** `onMemoryEvent` (`sharedRituals++`) и `rememberGift` (`giftsReceived++`, `cherishedGifts.add(...)`) полагаются на `adjustGratitude(...)` для выставления `dirty = true`. Когда `gratitude` достигает `100.0f`, флаг `dirty` не поднимается, и `MemoryStore` сохраняет устаревший кэш.
   - **Фикс (Этап 11):** Явно ставить `dirty = true` при любой мутации `sharedRituals`, `giftsReceived` или `cherishedGifts`.

4. **«Призрачный путь» 3D A* после `WorldCompanionManager.recallCompanion`**
   - **Где:** `WorldCompanionManager.java`.
   - **Причина:** `recallCompanion` не вызывает `companion.navigationService().clear()` и `getNavigation().stop()` после телепортации/смены измерения — 20 Hz `tickSteering` продолжает вести Друга к старой точке.
   - **Фикс (Этап 11):** Всегда вызывать `getNavigation().stop(); navigationService().clear(); btRunner().wakeUp();` после `snapTo` и `teleportTo`.

5. **2 из 5 `CoreReactionRules` не срабатывают + не подключён `driftMoodTowardBaseline`**
   - **Где:** `CoreReactionRules.java`, `SituationSensor.java`, `CompanionEntityView.java`, `MindStateComponent.java`.
   - **Причина:** `PROTECTED_OWNER` и `TASK_COMPLETED` пишутся только в `EpisodicMemory`, но не публикуются в `BrainEventBus`; `driftMoodTowardBaseline` не вызывается в `src/main`.
   - **Фикс (Этапы 11–12):** Публиковать `BrainEvent` из `completeActiveTask`/`failActiveTask`/`ProtectOwnerImpulse` и перевести затухание эмоций/настроения в периодическую механику `EmotionDecayMechanic`.

### Средние (P2)
6. **Устаревший кэш `SkillComponent.cachedModifiers` после `/reload`:** Добавить `AtomicInteger revision` в `SkillRegistry` и сравнивать ревизию в `SkillComponent.modifiers()`.
7. **Отмена приказа в выгруженном чанке и ранняя публикация `fireTaskStarted`:** Всегда вызывать `WorldCompanionManager.clearTaskQueue(playerUuid)` при отмене; публиковать `fireTaskStarted` строго при активации задачи в `ActiveTaskBranchNode`.
8. **Голодание 2-поточного пула `DialogueService` и несовпадение имён `BondTier` (`PARTNER`/`BEST_FRIEND`):** Перевести `DialogueService` на виртуальные потоки Java 25 (`Executors.newVirtualThreadPerTaskExecutor()` + `Semaphore(8)`), учитывать остаток дедлайна в цепочке фоллбэков, доставлять текстовые ответы даже при `RESPAWNING` и исправить маппинг `PARTNER` / `BEST_FRIEND` в `OfflineFallbackProvider`.
9. **Лишние аллокации в `syncRuntimeState` (каждые 40t), отсутствие `stillValid` в `ToggleGiftC2SPayload`, клэмп `<= 0` в `SoulMateConfig`:** Добавить счётчики ревизий в `InventoryComponent`/`SpatialMemory`/`LongTermMemory`; проверять `menu.stillValid(player)` в `ToggleGiftC2SPayload`; направлять щиты в `SLOT_OFFHAND` в `quickMoveStack`; исправить `clampInt`/`clampDouble` для поддержки `0` и валидации пустых эндпоинтов.

---

## 2. Выполненная чистка репозитория (Мусор и устаревшие файлы)
- **Удалены устаревшие дизайн-документы и 13.8 МБ старых макетов:**
  - `ACTIVE_EXPLORATION_DESIGN.md`, `BRAIN_V2_1_DESIGN.md`, `BRAIN_V2_2_DESIGN.md`, `MEMORY_V2_DESIGN.md`
  - `audit, docs, issues/` (4 устаревших декабрьских аудита, полностью закрытых в Этапах 5–10)
  - `concepts interface/` (6 тяжёлых JPEG-макетов Этапа 6)
- **Удалён мёртвый код:**
  - `SkillsPlaceholderUiTab.java`
  - `OpenCompanionMenuS2CPayload.java` + устаревшие ветки в `SoulMateNetworking` и `SoulMateClientNetworking`
  - Устаревший `@Deprecated` метод `BagControl.tryAcquireHarvestToolFromBaseChest` и его реализация в `CompanionSubViews`

---

## 3. Спецификация максимально настраиваемого `SoulMateConfig` v2 (`config/soulmate.json`)

Конфиг разбивается на 7 логических секций с автоматической миграцией плоских ключей v1 и поддержкой `/companion config reload`:

| Секция | Параметры и значения по умолчанию | Что управляет |
|---|---|---|
| **`navigation`** | `astarMaxNodes` (`900`), `astarTimeBudgetNanos` (`1200000`), `globalAstarTimeBudgetNanos` (`2500000`), `teleportFallbackDistance` (`28.0`), `exploreSearchRadius` (`72`), `maxExploreSeconds` (`75`) | Точность и бюджет 3D A*, дальность телепортации и разведки |
| **`survivalAndSafety`** | `autoSpawnOnJoin` (`true`), `hungerEnabled` (`true`), `autoArmorEnabled` (`true`), `ownerFriendlyFire` (`false`), `allowTerrainModification` (`false`), `respectMobGriefing` (`true`), `allowAutoContainerAccess` (`true`), `allowUnrememberedChestBorrowing` (`false`), `respawnCooldownTicks` (`100`) | Выживание, анти-грифинг, защита построек/сундуков, кулдаун возрождения |
| **`progressionAndCoop`** | `zeroStartProgressionEnabled` (`true`), `observationalXpMultiplier` (`1.0`, `0..5`), `practiceXpMultiplier` (`1.0`, `0..5`), `showLearningMoments` (`true`), `proactiveCoopEnabled` (`true`), `proactiveCoopInFollowStance` (`true`), `proactiveEngagementThreshold` (`1.0`, `0.5..3`), `homeDiscoveryEnabled` (`true`), `homeComfortRoutinesEnabled` (`true`) | Обучение с нуля, скорость набора XP, проактивная помощь, привязанность к дому |
| **`personalityAndEmotions`** | `emotionsEnabled` (`true`), `personalityDriftRate` (`1.0`, `0..3`), `emotionDecayMultiplier` (`1.0`, `0.2..3`), `allowEmotionalOrderRefusals` (`true`), `burnoutDepressionEnabled` (`true`) | Включение/сила 12 эмоций, эволюция характера, эмоциональные отказы от приказов, выгорание |
| **`reactions`** | `environmentReactionsEnabled` (`true`), `playerReactionsEnabled` (`true`), `reactionFrequencyMultiplier` (`1.0`, `0..3`), `reactionGlobalVisualCooldownTicks` (`80`), `reactionGlobalVoiceCooldownTicks` (`240`), `reactionGlobalChatCooldownTicks` (`900`), `reactionThoughtDelivery` (`"actionbar"\|"chat"\|"off"`) | Вкл/выкл 100+ реакций на мир и 70+ на игрока, анти-спам кулдауны и канал показа мыслей |
| **`interactionsAndAnim`** | `tactileLmbInteractionsEnabled` (`true`), `tactileRequireEmptyHand` (`true`), `miniCutscenesEnabled` (`true`), `proceduralAnimationsEnabled` (`true`) | Тактильные действия ЛКМ (погладить/щёчка/плечо), мини-катсцены, процедурные анимации |
| **`dialogueAndNlu`** | `aiMode` (`"auto"`), `nluLocalFirstForCommands` (`true`), `nluFuzzyTypoTolerance` (`true`), `aiLocalEndpoint`, `aiLocalModel`, `aiApiEndpoint`, `aiApiModel`, `aiTimeoutSeconds` (`12`), `aiMaxTokens` (`220`), `aiHistoryTurns` (`8`) | Локальный NLU (8k+ фраз) перед LLM, допуск опечаток, настройки Ollama/OpenAI |

### 3.1 Внутриигровой UI конфигурации (`CompanionConfigScreen`) и защита панели вкладок `[K]`
- **Кнопка `[⚙]` в шапке `CompanionMenuScreen`** (а также `/companion config`) открывает полнофункциональный `CompanionConfigScreen`:
  - Боковая навигация по всем 7 секциям конфига (`Навигация`, `Выживание`, `Обучение и Дом`, `Характер и Эмоции`, `Реакции`, `Интеракции`, `Диалог и NLU`).
  - Строка поиска по параметрам, тумблеры и слайдеры, кнопка `[Сброс]` на каждую секцию и пакет `UpdateConfigC2SPayload` (проверка OP/синглплеера для серверных правил; мгновенное сохранение для клиентских настроек).
- **Защита от переполнения вкладок в `[K]`:** при превышении ширины панели (`panelW - 24`) в нижней панели автоматически появляются стрелки пагинации `◀ / ▶`, гарантируя отсутствие обрезки в `ru_ru` / `en_us` на любых разрешениях и с клиентскими аддонами.
