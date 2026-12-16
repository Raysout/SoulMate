# Поэтапный план реализации (Roadmap) — SoulMate

> Выполняй этапы **строго последовательно**. Не переходи к следующему этапу без сборки, проверки текущего этапа в реальном клиенте (`./gradlew runClient` и/или `runClientGameTest`), обновления `MODLOG.md` / `STATUS.md` и отдельного git-коммита.
> **Сквозной инвариант всех этапов:** каждый этап проектируется по принципу **Open-Closed / Registry-First**, чтобы любую новую фичу (память, вкладку UI, HUD-виджет, навык, диалог, клип анимации, приказ, просьбу) можно было добавить через реестр/SPI/датапак **без переписывания логики ядра**.

---

## Зафиксированные геймплейные решения по умолчанию

| Вопрос | Решение по умолчанию | Этап |
|---|---|---|
| Гибель Друга | Не перманентная: профиль, память, навыки и инвентарь сохраняются, Друг возрождается рядом с игроком через кулдаун (настраивается в конфиге). | Этап 1 |
| Смена измерения | Друг переносится вслед за игроком в Nether/End (если не в `STAY` и не `DISMISSED`). | Этап 1 |
| Звуки на MVP | Минимум 5 базовых событий × 2 пола в формате mono `.ogg` + поддержка пользовательских паков в `config/soulmate/voices/`. | Этап 2 |
| Женский слой и броня | `BuiltinFemaleChestLayer` скрывается при надетом нагруднике; при наличии FGM 5.0.0+ автоматически делегирует рендер ему. | Этап 2 |
| Анти-грифинг в задачах | Рубим только естественные деревья (`TreeStructureClassifier`), не трогаем постройки/приваты/загоны/именованных животных/чужой и посмертный дроп. | Этапы 3–5 |
| Обращение в чате | Префикс `@<ИмяДруга>`, команда `/sm <текст>`, плюс подключаемая вкладка чата в модульном меню Друга. | Этап 8 |

---

## Этапы 0–4 (Завершены и проверены на `6c820db`)

- **Этап 0:** Разведка, каркас Minecraft 26.3 Fabric (Java 25, Loom 1.19.7, без `mappings`), `Identifier`, лаборатория — **Завершён**.
- **Этап 1:** Ядро BT + Thin Entity + `WorldCompanionManager` + персистентность + `soulmate_addon` — **Завершён**.
- **Этап 2:** Онбординг, `ProfileComponent`, пол, mono-голоса, скины (`SkinValidator` + `ServerSkinStorage` + `AsyncSkinManager`), `BuiltinFemaleChestLayer` + FGM 5.0.0+ — **Завершён**.
- **Этап 3:** `CompanionTaskRegistry` + 3 приказа (`ChopWoodTask`, `FindFoodTask`, `MineBlocksTask`) + `InventoryComponent` + `TaskQueueComponent` — **Завершён**.
- **Этап 4 + Мозг v2–v2.5 + Харденинг (P0–P3):** `RequestHandlerRegistry` (3 просьбы), ядровый 3D A* + `GlobalPathingBudget` + плавание + двери/леса, 12 `UtilityImpulse`, 3 рефлекса, 2 механики (`Hunger`, `AutoArmor`), базовый слой Memory v2 (`MemoryStore`, `SpatialMemory`, `LongTermMemory`, `WaypointMemory`), харденинг P0–P3 (`113` JUnit 5 тестов + `ClientGameTest`) — **Завершён**.

---

## Этап 5: Хотфиксы аудита и Память Друга v3 (Когнитивное завершение)

**Цель:** Закрыть все выявленные пост-`6c820db` баги (раздел 7.2 `ARCHITECTURE.md`) и превратить полуподключённый Memory v2 в полноценную, расширяемую когнитивную память Друга.

- **Задачи:**
  1. **Хотфиксы P0/P1 аудита:**
     - Отфильтровать `isSafeForPassivePickup` в `WorldPerceptionService` (`findNearestCollectibleDrop`, `findSafeFoodTarget`) — устранить бесконечный цикл на защищённом дропе.
     - Подключить `UseBlockCallback` в `WorldPermissionService.canInteractBlock` для совместимости с модами приватов.
     - Исправить гонку `UploadSkinC2SPayload` vs `SaveProfileC2SPayload` (подтверждение загрузки / сброс бэкоффа).
     - Закрыть обход `autoSpawnOnJoin = false` в `WorldCompanionManager.onPlayerChangedDimension` и `applyProfileUpdate`.
     - Синхронно очищать `WorldCompanionManager.taskQueues` при `cancelOrders` и `onCompanionDied`.
     - Выровнять сетевой протокол: единый `checkProtocolVersion` на всех C2S, `protocolVersion` + `canSend` в `PlayCompanionVoiceS2CPayload`, `PlayerLookup.tracking(companion)` в `broadcastProfileSync`; сделать `VoicePackRegistry` потокобезопасным.
  2. **Умный `MemoryStore` и расширение `MemoryModule` SPI:**
     - Исправить `encodeAll(forRespawn)` для неактивированных модулей в `preservedRawData` и ленивую гидратацию в `compactSummary()`.
     - Добавить помодульный `dirty`-кэш сериализованного JSON в `MemoryStore.Entry`.
     - Добавить default-хуки в `MemoryModule`: `onBrainEvent`, `onConsolidate`, `exportFacts(MemoryFactQuery)`.
     - Зарегистрировать `MemoryConsolidatorRegistry` (`SoulMateRegistries#registerMemoryConsolidator`) и конвейер консолидации (раз в 200 тиков + сон/завершение задачи/смерть).
  3. **Новые подключаемые модули памяти и интеграция:**
     - **`WaypointMemory` v2 + `WaypointGraphRouter`:** авто-ориентиры (`LandmarkConsolidator`), `/companion waypoint set|remove|list|goto`, разреженный граф рёбер и маршрутизация дальних целей (`> 32` блоков / `PARTIAL`) поверх 3D A*.
     - **`OwnerPreferenceMemory` (`soulmate:owner_preferences`):** стиль игрока, топ-5 любимых блюд с персистентными счётчиками (реально используется `CareForOwnerImpulse`, `AskForItemRequest`, `FindFoodTask`), предпочтительная стойка.
     - **`RelationshipMemory` (`soulmate:relationship`):** уровни близости (`STRANGER → SOULMATE`), реестр и авто-метка личных подарков `soulmate_gift`, совместные ритуалы.
     - **`SemanticFactMemory` (`soulmate:semantic_facts`):** до 48 фактов с salience и top-K выборкой.
     - **`MemoryQueryFacade` (`companion.mind().query()`) + 5 dogfood `ReactionRule`s** в `SoulMateCoreAddon`.
- **Критерий приёмки (DoD):**
  - JUnit 5 тесты на все багфиксы, `MemoryStore` dirty-кэш/respawn-eviction, `WaypointGraphRouter`, `OwnerPreferenceMemory`, `RelationshipMemory`, `SemanticFactMemory` и `MemoryConsolidationPipeline`.
  - В `ClientGameTest`: Друг не зацикливается на чужом дропе, строит дальний маршрут через `WaypointMemory`, использует любимую еду владельца и сохраняет все модули памяти после перезахода.

---

## Этап 6: Полный модульный интерфейс и 32-слотовый контейнер экипировки

**Цель:** Построить единую, расширяемую UI-платформу (вкладки, live-секции, HUD, радиальное меню, полноценный инвентарь экипировки), чтобы этапы 7–8 и аддоны подключали свой UI без правки `CompanionMenuScreen`.

- **Задачи:**
  1. **Расширяемая live-синхронизация:** `CompanionDataSectionRegistry` (`SoulMateRegistries#registerUiSection`), `OpenMenuSessionTracker`, `CompanionMenuSyncS2CPayload` (обновление раз в 10 тиков / по dirty) и `CloseCompanionMenuC2SPayload`.
  2. **Клиентские UI-реестры:** `CompanionUiTabRegistry` (с сохранением черновиков форм при ресайзе/скролле), `CompanionHudWidgetRegistry` (компактная HUD-карточка статуса Друга), `CompanionOverlayRegistry` (радиальное меню быстрого доступа по хоткею).
  3. **Единая дизайн-система:** `SoulMateTheme`, `ScrollListWidget`, `ParamFormWidget` (скролл для `3..N` параметров без наложений).
  4. **32-слотовый `CompanionEquipmentMenu`:** 6 слотов экипировки (`HEAD`, `CHEST`, `LEGS`, `FEET`, `MAINHAND`, `OFFHAND`) + 26 слотов рюкзака + переключатель «Личный подарок» (`soulmate_gift`) + 3D-превью Друга + dirty-сброс вместо JSON-кодирования на каждый клик.
  5. **5 встроенных вкладок в `CompanionMenuScreen`:** `overview`, `orders`, `requests`, `journal` (память Этапа 5: вехи, путевые точки, сундуки, опасности, отношения), `appearance` (профиль, FGM, голоса, ack-синхронизированные скины).
- **Критерий приёмки (DoD):**
  - Все 6 слотов брони/рук доступны и сохраняются; при ресайзе и скролле поля ввода не сбрасываются; 3+ параметра в приказах не перекрывают кнопки; добавление новой вкладки не требует правки `CompanionMenuScreen`.
  - Скриншоты всех вкладок и 32-слотового инвентаря проверены в `ClientGameTest` (0 наложений, 100% i18n `en_us`/`ru_ru`).

---

## Этап 7: Data-Driven Ветка навыков (`SkillRegistry`)

**Цель:** Ввести data-driven прогрессию, прокачиваемую совместными действиями игрока и Друга, подключаемую в Этап 6 без переписывания UI.

- **Задачи:**
  1. `SkillEventBus` (XP от совместных действий игрока и Друга), `SkillRegistry` (`data/<namespace>/soulmate/skills/`), `SkillEffectRegistry` и `SkillComponent` (персистентность + `SkillUiSection`).
  2. Стартовые ветки (*Лесоруб / Добыча*, *Выживание / Поиск еды*, *Сопровождение / Помощь*), реально подключённые через `SkillModifierQuery` (скорость, радиус сканирования, бонусный дроп, разблокировка `requiredSkills`).
  3. Подключаемая вкладка `SkillsUiTab` в `CompanionUiTabRegistry` (Этап 6).
  4. Дополнить `EXTENDING.md` рецептом добавления нового навыка через датапак и `SkillEffect`.
- **Критерий приёмки (DoD):**
  - В реальной игре действия игрока и Друга начисляют XP, открывают узлы в `SkillsUiTab`, а открытый навык измеримо ускоряет/улучшает BT-задачи и открывает заблокированные приказы.

---

## Этап 8: Чат, легковесный ИИ и `IntentBridge`

**Цель:** Живое общение с Другом и управление его действиями естественным языком без фризов главного потока, с опорой на Память v3 (Этап 5) и Навыки (Этап 7).

- **Задачи:**
  1. Асинхронный `DialogueService` (daemon-пул, таймауты, rate-limit, shutdown при остановке сервера).
  2. `DialogueProviderRegistry` + конфиг (`ai.mode`: `auto` | `local` | `api` | `offline`) + 3 провайдера: `LocalLlmProvider`, `OpenAiCompatProvider` (ключ только из `SOULMATE_API_KEY`/игнорируемого локального конфига, никогда не логируется), `OfflineFallbackProvider`.
  3. Компактный `DialogueContext` на базе `MemoryQueryFacade` (Этап 5) + авто-генерируемая Tool Schema из `CompanionTaskRegistry` и `RequestHandlerRegistry` (с учётом открытых навыков Этапа 7).
  4. `IntentBridge` + JUnit-тесты на устойчивый парсинг (обычный текст, markdown-JSON, битый JSON, несуществующее действие, закрытый навык, лимиты параметров).
  5. Интеграция через `@<Имя>`, `/sm <текст>` и вкладку `ChatUiTab` (в `CompanionUiTabRegistry` Этапа 6).
- **Критерий приёмки (DoD):**
  - JUnit-тесты `IntentBridge` проходят; в реальном клиенте нет фризов, офлайн-режим и LLM-провайдеры отвечают с учётом памяти и запускают приказы через BT.

---

## Этап 9: Встроенный движок плавных анимаций (Clean-Room)

**Цель:** Придать Другу живую процедурную пластику движений и эмоций, расширяемую через реестр и ресурс-паки.

- **Задачи:**
  1. Процедурная база в `CompanionModel`: дыхание, наклон при разгоне и крен в поворотах, прыжок и мягкое приземление, плавные переходы *стойка ↔ ходьба ↔ присед ↔ плавание*, выразительные замахи.
  2. `CompanionAnimationClipRegistry` + слой поз и эмоций из `ExpressionState`/`Posture`/`Gesture` + опциональные JSON-клипы из ресурс-паков.
  3. 100% совместимость с `BuiltinFemaleChestLayer`, `FemaleGenderCompatLayer` и Look-Before-Act.
- **Критерий приёмки (DoD):**
  - В реальном клиенте анимации плавно переходят между состояниями без клиппинга с бронёй и женскими слоями.

---

## Этап 10: Полное допиливание Addon API v1.0, профилирование и финализация

**Цель:** Зафиксировать чистый, стабильный, версионированный Addon SDK (common + client), профилировать производительность и довести мод до релизного качества.

- **Задачи:**
  1. **Очистка `CompanionView`:** удалить все 26 `@Deprecated` методов, перевести остатки вызовов на суб-фасады (`body/motor/world/bag/social/mind/orders/skills`), zero-allocation `NOOP`-синглтоны.
  2. **Публичный API v1.0:** read-only `RegistryView<T>` на `SoulMateApi.registries()`, `SoulMateApiVersion(1, 0, 0)`, клиентский entrypoint `"soulmate_client_addon"` (`SoulMateClientAddon` + `SoulMateClientRegistries` для вкладок, HUD, оверлеев, визуальных слоёв и анимаций).
  3. **`SoulMateEvents` v2:** `try/catch`-изоляция слушателей, cancellable pre-хуки (`BEFORE_TASK_START`, `BEFORE_REQUEST_EVALUATE`, `BEFORE_DIALOGUE_TURN`) и полные lifecycle-события.
  4. **CI-гарантии и публикация:** Gradle `CheckApiIsolationTask` (проверка 0 импортов внутренних пакетов из `api/**`), настройка `maven-publish`, эталонный тестовый `SampleAddon` (common + client contract tests), добавление `LICENSE` и метаданных `fabric.mod.json`.
  5. **Профилирование и полная регрессия:** замер MSPT/TPS (10–20 Друзей), полная регрессия `ClientGameTest` (включая боевой `CoverOwnerNode`, `SurvivalNode` лава/урон, ПКМ `mobInteract`), актуализация `ARCHITECTURE.md`, `EXTENDING.md`, `README.md`, `STATUS.md`.
- **Критерий приёмки (DoD):**
  - `CheckApiIsolationTask`, `SampleAddon` тесты, все JUnit 5 и полный `ClientGameTest` проходят с 0 ошибками; документация для игроков и разработчиков аддонов полностью актуальна.

---

# Глава 2: «Живой Друг» (Этапы 11–18)

> Подробные архитектурные спецификации и каталоги вынесены в:
> - `docs/chapter2/GLOBAL_AUDIT_REPORT.md` — аудит Главы 1 (9 багов P1/P2), чистка, `SoulMateConfig` v2 + `CompanionConfigScreen`
> - `docs/chapter2/CHAPTER_2_BRAIN_MEMORY_EMOTIONS.md` — Память v4, 12 эмоций, 4 оси характера, Мозг v3 (8 веток + наблюдательное обучение + Дом v2), UI Этапов 12–14
> - `docs/chapter2/CHAPTER_2_NLU_INTERACTIONS_ANIMATIONS_UI.md` — NLU на 8 000+ фраз + локализация целей, Студия анимаций `tools/anim_studio/`, 12+ взаимодействий, UI Этапов 15–18
> - `docs/chapter2/catalogs/ENVIRONMENT_REACTIONS_CATALOG.md` — полный каталог **107 реакций на окружающую среду** (6 пакетов)
> - `docs/chapter2/catalogs/PLAYER_REACTIONS_CATALOG.md` — полный каталог **76 реакций на действия игрока** (6 пакетов)
> - `docs/chapter2/catalogs/NLU_PHRASES_AND_REPLIES_CATALOG.md` — грамматика **10 880+ уникальных фраз** RU/EN, 120+ локализованных целей и матрица эмоциональных реплик (4 тона × 12 эмоций)

## Этап 11: Хотфиксы глобального аудита (#1–#9), финальная чистка и `SoulMateConfig` v2
- Закрыть все 9 P1/P2 дефектов из `GLOBAL_AUDIT_REPORT.md` (GUI-кукла `CompanionAnimState`, дальний `WaypointGoto`, `RelationshipMemory` dirty при `gratitude == 100`, `recallCompanion` очистка A*, публикация `BrainEvent`, ревизия `SkillRegistry` при `/reload`, выгруженный чанк `cancel`, виртуальные потоки `DialogueService` + RU `BondTier`, `stillValid` и ревизии синка).
- Внедрить 7-секционный `SoulMateConfig` v2 с миграцией v1 и `/companion config reload`.

## Этап 12: Память v4 — 12 эмоций, 4 оси характера и UI «Душа» + Конфиг v2
- `EmotionPersonalityMemory` (`12` эмоций: радость, грусть, депрессия, злость, обида, привязанность, любопытство, тревога, гордость, благодарность, игривость, одиночество; `4` оси характера), `EmotionDecayMechanic`, `OrderAcceptancePolicy` (эмоциональные отказы).
- **UI:** новая вкладка **`PsycheUiTab` («Душа»)** с 4 биполярными шкалами характера, сеткой 12 эмоций с тултипами (*причина + как успокоить*), баннером тона/отказа; шаг «Характер» в `OnboardingScreen`; индикатор доминирующей эмоции в HUD; внутриигровой 7-секционный **`CompanionConfigScreen`** (`[⚙]` в шапке `[K]`) + пагинация `◀ / ▶` нижней панели вкладок.

## Этап 13: Мозг v3 (Наблюдательное обучение с нуля + Проактивная помощь), Дом v2 и Инспектор Дома
- `LifeBranchRegistry` (8 веток: Лесоруб, Шахтёр, Садовод, Строитель, Охотник, Исследователь, Защитник, Мастер дома), `BranchProgressionMemory`, `OwnerEngagementTracker`, видимые моменты озарения, `ProactiveCoopImpulse`, `HomeAttachmentMemory` + `HomeEvidenceEvaluator` (гистерезис 2 проверок + переезд) + `HomeComfortImpulse`.
- **UI:** золотой HUD-тост «Озарение» (`LearningMomentS2CPayload`) и бейдж активного коопа; подвкладки в `JournalUiTab` (`[ Дом и уют ]` с 6 шкалами улик, точками гистерезиса `●○`, `[Идти домой]` / `[Сбросить дом]` | `[ Прогресс ]` | `[ Память ]`).

## Этап 14: 100+ Реакций на окружающую среду, 70+ Реакций на игрока и 3D-облачко мыслей
- `EnvironmentReactionRegistry` (105+ JSON-правил в 6 пакетах), `PlayerReactionRegistry` (75+ JSON-правил в 6 пакетах), `ReactionDatapackLoader`, `ReactionArbiter` (3-уровневый анти-спам), `EnvironmentReactionSensor`, `PlayerActionReactionBridge`.
- **UI:** плавное **3D-облачко мыслей** над головой Друга (`CompanionReactionS2CPayload`, с поддержкой `overhead | actionbar | chat | off`) + подвкладка `[ Реакции ]` в `JournalUiTab` с фильтрами `[Все | Мир | Игрок]` и кнопкой `[Тихий режим]`.

## Этап 15: `IntentBridge` v2 — Композиционный NLU (8 000+ фраз), Локализация целей и Умный `ChatUiTab` v2
- `IntentPatternRegistry`, `NluTokenizer` (стемминг + опечатки), `CompositionalNluEngine` (`>= 8 000` уникальных RU/EN фраз, проверенных автотестом), `LocalizedTargetResolver` (RU/EN названия блоков/предметов в приказах), `EmotionAwareReplyComposer`.
- **UI:** обновлённый **`ChatUiTab` v2** — живая плашка **Intent Preview** над полем ввода (`✓ Приказ: Шахта • 16× Железная руда` / `🔒 Нужен навык`), кликабельные чипы автодополнения RU/EN целей, прокрутка истории колёсиком и категорийные быстрые фразы.

## Этап 16: Clean-Room Студия анимаций (`tools/anim_studio/`), Движок анимаций v2 и Просмотрщик клипов
- Браузерный редактор/превьюер анимаций с 3D-моделью 64×64 и валидатором `PoseBuffer`; 4-слойный `ProceduralAnimationEngine` v2 + `PlayCompanionClipS2CPayload` + 24+ JSON-клипа эмоций, реакций и катсцен.
- **UI:** веб-GUI `tools/anim_studio/index.html` + внутриигровой стенд **`CompanionAnimPreviewScreen`** (`/companion anim preview` с фильтром слоёв, таймлайном, кнопкой `[Перезагрузить клипы]` и живой 3D-куклой).

## Этап 17: 12+ Взаимодействий с Другом (4 тактильных ЛКМ + 8 мини-катсцен) и Тактильный HUD
- `CompanionInteractionRegistry`, `CompanionHitZoneResolver`, `TactileInteractionClientController` (погладить, подёргать за щёчку, похлопать по плечу, взъерошить волосы с удержанием ЛКМ и вождением по зоне) + `InteractionDirector` (обнять, дать пять, подарить предмет, потанцевать, посидеть у костра, поделиться едой, подбодрить, извиниться).
- **UI:** интерактивная **дуга прогресса тактильного прицела** (`soulmate:tactile_aim`) с подсветкой зоны и всплывающими чипами эмоций (`+Нежность`, `Обида снята`) + кнопка `[♥ Действия]` в `OverviewUiTab`.

## Этап 18: Круговое меню `[G]` с категориями, Полноэкранное Дерево навыков `[J]` и Финальная проверка
- **UI:** категории «Действия» ↔ «Приказы» в `[G]` (переключение скроллом/ПКМ/`[Tab]` + пагинация `Page 1/2` + локализованный поиск целей); вынос 8-веточного дерева навыков на клавишу `[J]` (`CompanionSkillTreeScreen` с перетаскиванием/зумом, шкалами наблюдательного XP, тултипами *«Как учится»* и кнопкой `[✦]` в шапке `[K]`); 100% паритет `en_us`/`ru_ru`, `checkApiIsolation`, бенчмарк 20 Друзей, `runClientGameTest` и обновление всей документации.

---

# Глава 3: «Полная связность, Hands-On интерактив и Глубокие поднавыки» (Этапы 19–24)

> Мастер-план аудита, решение по библиотекам анимаций и отдельные подробные ТЗ для каждого этапа вынесены в `docs/chapter3/`:
> - `docs/chapter3/CHAPTER_3_AUDIT_AND_MASTER_PLAN.md` — итоги глобального аудита, исправленные баги, выбор анимационной архитектуры (`ProceduralAnimationEngine` + `FirstPersonInteractionHandMixin` + опциональный `playerAnimator` soft-compat) и карта полной связности.
> - `docs/chapter3/STAGE_19_AUDIT_FIXES_AND_LLM_REMOVAL.md` — полное удаление внешних LLM/API и вкладки `ChatUiTab`, синхронный `< 0.5 ms` `OfflineFallbackProvider` + NLU, `PROTOCOL_VERSION = 17`.
> - `docs/chapter3/STAGE_20_EMERGENT_CHARACTER_AND_UNIFIED_LINKING.md` — удаление ручного выбора характера (`SaveCharacterAxesC2SPayload` и пресетов), старт `Tabula Rasa`, единая шина `CharacterTraitBus` (28 микро-стимулов) с 3-слойным анти-спам балансом и `PsycheUiTab` v2.
> - `docs/chapter3/STAGE_21_REACTION_TRIGGERS_AND_FULL_ANIMATION_COVERAGE.md` — истинные небесные часы `WorldClockHelper` (`getOverworldClockTime()`), 6 независимых проб среды + Rising-Edge гистерезис для всех 183 реакций (`107` env + `76` player) и расширение клипов анимаций до `48+`.
> - `docs/chapter3/STAGE_22_HANDS_ON_INTERACTIVE_CUTSCENES.md` — ветка BT Priority `150`, 4-фазный `InteractiveCutsceneDirector` (`APPROACH -> INTRO_POSE -> HANDS_ON_INTERACTIVE -> OUTRO`) для всех 12 взаимодействий в стиле Hands-On Delight + `FirstPersonInteractionHandMixin` + опциональный `PlayerAnimatorBridge`.
> - `docs/chapter3/STAGE_23_DEEP_SUBSKILLS_AND_TOOL_TIERS.md` — 52 data-driven поднавыка по 8 категориям, `CompanionToolGatePolicy` (`WOOD -> STONE -> IRON -> DIAMOND -> NETHERITE`), авто-посадка саженцев/огорода, компостер, рыбалка `FishWaterTask`, уход за печами, активный щит и `CompanionSkillTreeScreen` v2 (`[J]`).
> - `docs/chapter3/STAGE_24_PROACTIVE_GREETINGS_CONSENT_AND_BALANCE.md` — проактивные приветствия при входе/разлуке (`ProactiveGreetingService`), неблокирующие запросы согласия (`ConsentPromptHudWidget` `[Y] Да ♥ / [N] Не сейчас` с `0` штрафа за отказ), финальная балансировка очков и сквозной интеграционный аудит.

## Этап 19: Чистка аудита, полное удаление LLM / API и `ChatUiTab`
- Удалить `LocalLlmProvider`, `OpenAiCompatProvider`, `OpenAiCompatHttpHelper`, `AiSecretResolver`, `AiProviderAutoDetector`, `DialogueToolSchemaBuilder`, пакеты `SaveApiKey`/`SetAiMode`/`SendChatMessage`, команду `/companion ai` и `ChatUiTab`; перевести `DialogueService` на синхронный `< 0.5 ms` NLU + `OfflineFallbackProvider`, оставив в `[K]` 4 просторные вкладки.

## Этап 20: Эмерджентный характер, удаление ручного выбора и Единая шина `CharacterTraitBus`
- Удалить `SaveCharacterAxesC2SPayload` и 4 кнопки пресетов в `PsycheUiTab`; старт с `Tabula Rasa`; подключить `CharacterTraitBus` (28 `TraitStimulus`) во все подсистемы с 3-слойным анти-спамом (асимптотический демпфер + привыкание + дневной потолок `<= 0.12/день`); обновить `PsycheUiTab` v2 (архетип, 6 качеств, топ-3 драйвера).

## Этап 21: Переработка всех 183 триггеров реакций (`WorldClock` + Rising-Edge) и 48+ анимаций
- Внедрить `WorldClockHelper` (`level.getOverworldClockTime()` + `!hasFixedTime()`), 6 независимых проб среды и `PlayerActionReactionTracker` с `false -> true` rising-edge гистерезисом (`>= 200t`), добавить 18 новых JSON-клипов анимаций (`48+` итого) и частицы на каждую реакцию.

## Этап 22: Hands-On интерактивные катсцены в геймплее и Mixin рук от 1-го лица
- Ввести ветку BT Priority `150` и 4-фазный `InteractiveCutsceneDirector` (`APPROACH -> INTRO_POSE -> HANDS_ON_INTERACTIVE -> OUTRO`) для всех 12 взаимодействий; добавить клиентский `FirstPersonInteractionHandMixin` (1st-person руки игрока в стиле Hands-On Delight) и опциональный `PlayerAnimatorBridge` (`MethodHandle` soft-compat).

## Этап 23: Полная переработка навыков — 8 категорий, 52 поднавыка и тиры инструментов
- Объединить `BranchProgressionMemory` и `SkillRegistry` в 52 JSON-поднавыка across 8 категорий; внедрить `CompanionToolGatePolicy` (`WOOD -> NETHERITE`), авто-посадку саженцев/огорода, компостер, рыбалку (`FishWaterTask`), уход за печами, активный щит и полноэкранный Master-Detail `[J]` `CompanionSkillTreeScreen` v2.

## Этап 24: Проактивные приветствия, запросы согласия, финальный баланс и аудит
- Внедрить `ProactiveGreetingService` + `GreetingApproachImpulse`, `ConsentPromptManager` + `ConsentPromptHudWidget` (`[Y] Да ♥ / [N] Не сейчас` + чат/NLU, 0 штрафа при отказе), финальную балансировку очков и сквозной `Stage24CrossSystemIntegrationTest` + `runClientGameTest`.
