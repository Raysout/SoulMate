# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-13  
**Текущий этап:** Этап 4 + **Мозг v2.5 / Аудит и харденинг (Фазы 0–4: P0–P3)** завершены и проверены → готов переход на **Этап 5 (Ветка навыков)**

---

## Прогресс по этапам

| Этап | Название | Статус | Проверено в реальной игре |
|---:|---|---|---|
| **0** | Разведка, каркас 26.3 Fabric и лаборатория | **Завершён** | Да (`runClient`, 0 ошибок мода) |
| **1** | Ядро BT + Thin Entity + Персистентность | **Завершён** | Да (`runClientGameTest` + JUnit 5) |
| **2** | Онбординг, Профиль, Пол, Свои голоса, Скины, FGM 5.0.0+ | **Завершён** | Да (`runClientGameTest` + скриншоты + реальный FGM JAR) |
| **3** | Система приказов (`CompanionTaskRegistry`) + 3 действия | **Завершён** | Да (`runClientGameTest` + скриншот UI) |
| **4** | Функция «Попросить» + Ядровый 3D A* + Плавание + **Мозг v2 / v2.1 / v2.2 / v2.5 + Харденинг (P0–P3)** | **Завершён** | Да (`runClientGameTest` + **113 JUnit 5**) |
| **5** | Ветка навыков (`SkillRegistry`, data-driven) | Не начат | — |
| **6** | Чат + легковесный ИИ + `IntentBridge` | Не начат | — |
| **7** | Встроенный движок плавных анимаций (Clean-Room), оптимизация, финализация | Запланирован | Записано в `ROADMAP.md` |

---

## Что реально проверено на Этапе 4 + Мозге v2–v2.5 + Харденинге (2026-12-13)
- **JUnit 5 (`.\gradlew.bat build`):** **113 тестов** (17 наборов, включая `MinusyFixesTest`, `Wave1SafetyPoliciesTest`, `Wave2And3FixesTest`, `MemoryStoreTest`, `Phase2SecurityAndBudgetTest`, `Phase3MemoryAndPathingTest`, `LocalizationParityTest`), 0 ошибок.
- **Пост-`db1ef64` харденинг и полировка (Waves 1–4):**
  - **P0 (безопасность в мире и бою):** безопасная телепортация (`findSafePosNear`/`teleportForFollow` без телепорта при элитрах/`SPECTATOR`/`STAY`), локальный отход от опасности с сохранением `STAY` и тушением огня у воды без петли телепорта, `TreeStructureClassifier` (защита бревенчатых построек), `LivestockEnclosureDetector` + 24-блочная безопасная зона вокруг базы/якоря, защита именованных и непровоцированных нейтральных мобов, защита союзников/жителей/питомцев на линии огня лука.
  - **P1 (приваты, сундуки, сеть, персистенция, UI/i18n):** постоянная проверка чужих дропов/воронок, `UseBlockCallback` в `WorldPermissionService` + `DoorGateStepHandler`, доверенные сундуки (`allowUnrememberedChestBorrowing = false`) + возврат позаимствованного инструмента после `MineBlocksTask`, запрет ломать `BlockEntity` и расширенный `mine_denylist`, `IdentifierArgument.id()` + `greedyString()` в командах и подсказка `/companion summon`, `SkinRequestStatusS2CPayload` (`PROTOCOL_VERSION = 4`) + 10с TTL в `AsyncSkinManager` + предупреждение о несовпадении протокола, персистенция очереди задач (`TaskQueueComponent.Snapshot` в `CompanionEntity`), безопасная кнопка `Cancel` / двухшаговый `Dismiss` в `OnboardingScreen`, `#soulmate:companion_forbidden_food` + `DataComponents.USE_REMAINDER`, полная локализация внутренних сообщений задач и запросов (`en_us`/`ru_ru`).
  - **P2–P3 (геймплей и документация):** честный пересев урожая со списанием семени из дропа, `SELF_THROWN_IGNORE_TICKS = 1200`, кулдаун ближнего боя 10 тиков + честный расчёт урона и зачарований (`EnchantmentHelper`), `README.md`.
- **Аудит и исправление багов (Фазы 0–4, P0–P3):**
  - **P0 (данные, безопасность, анти-грифинг):** `CompanionItemsSnapshot` + `stayAnchor` в `CompanionRecord` (сохранность рюкзака и 6 слотов экипировки при смерти/выгрузке/`STAY`/перезаходе, анти-дюп), fail-safe сохранение сырых данных и версионирование `MemoryStore`, защита `SkinValidator` от PNG-бомбы через `ImageReader`, `WorldPermissionService` (`GameRules.MOB_GRIEFING`, spawn protection, `mayInteract`, `PlayerBlockBreakEvents.BEFORE`, защита контейнеров/чужого дропа/воронок), теги `#soulmate:path_breakable` и `#soulmate:mine_denylist`, `allowTerrainModification = false` по умолчанию.
  - **P1 (мультиплеер, утечки, перф, геймплей):** `PacketRateLimiter` на всех C2S (`PROTOCOL_VERSION = 3`), асинхронный `ServerSkinStorage` с дисковыми квотами и рассылкой только `PlayerLookup.tracking`, `/companion dismiss|summon` + кнопка отказа в `OnboardingScreen`, исправления OpenAL (`CustomVoiceAudioPlayer`) и `AsyncSkinManager`, `GlobalPathingBudget` (2.5 мс/тик на весь сервер) + лимиты сканеров ≤ 256 проверок, клиентский `mobInteract` (`SynchedEntityData` `ownerUuid`), защита от friendly-fire владельца, безопасный спавн.
  - **P2–P3 (память, A*, архитектура, i18n, CI):** вытеснение вех в `LongTermMemory`, защита важных событий в `EpisodicMemory`, дрейф `mood`, учёт `placedBlocks` в 3D A*, `freeze()` реестров, `AutoCloseable`-отписка в `SoulMateEvents`, выделение `WorldChestToolService`, фикс папок голосов с пробелами/регистром, `BehaviorTreeRunner.wakeUp()`, ленивая сборка `UtilityDirector.debugSummary()`, Tab-Complete команд, полная локализация `en_us`/`ru_ru` с тестом паритета и GitHub Actions CI.
- **Мозг v2.2 (Алгоритм, тактика и планирование) в живом клиенте Minecraft 26.3 (`.\gradlew.bat runClientGameTest`, `2m 41s`):**
  - 3D A*: `DynamicPathPenalties` (Failure Heatmap при застреваниях + Threat-Weighted A* вокруг криперов), `Best-Partial-Path` (`PARTIAL` на дальних маршрутах `startH >= 18`), безопасный прыжок в глубокую воду с 4–10 блоков, исправлен скрытый баг `VerticalParkourRule` (выход из воды на берег теперь всегда идёт через `SWIM` и `CompanionSwimController`).
  - Тактика: `PersonalSpaceSolver` («вежливый» фланг вне прицела владельца при свободном следовании + расширение `YieldToBuilderReflex` на лук/арбалет/копание), `ThreatEvaluator` (ранжирование угроз + боковой стрейф против стрелков), автоэкипировка и поднятие щита (`OFFHAND`).
  - Когнитивное планирование: `BtNode.onPause` (пауза/возобновление `ChopWood`/`MineBlocks`/`FindFood` без сброса прогресса), мозговой TTL чёрный список целей и память ресурсных точек в `SpatialMemory`, резерв еды и блоков в `InventoryComponent`, Mini-GOAP подбор инструмента из сундука базы (`IRON_PICKAXE` → добыча `minecraft:iron_ore`).
  - Полная персистентность после перезахода: `uuid`, `name='Luna'`, `trust=36.5`, `food=18/20`, `stance=ASSIST`, `shield=true`, алмазная броня, `count=1`, 0 ошибок мода.
- **Мозг v2.1 (Фазы 1–5) в живом клиенте Minecraft 26.3 (`.\gradlew.bat runClientGameTest`, `2m 43s`):**
  - Движение: темп-матчинг под спринт игрока (~5.83 бл/с), упреждение цели 1.8 блока, плоский LOS String-Pulling, плавные прыжки без закручиваний.
  - Когнитивное ядро: `ExpressionState` (3 канала в `SynchedEntityData`), `PatternBuilder`, `BrainEventBus` + `ReactionRuleRegistry`, `OwnerBehaviorTracker`, `PersonalityProfile`, `SpatialMemory` (запомнил `CRAFTING_TABLE` как якорь базы).
  - Механики: `CompanionMechanicRegistry`, `HungerMechanic` + `EatWhenHungryImpulse` (голод `10 → 18/20`), `AutoArmorMechanic` (сам надел `DIAMOND_CHESTPLATE` из рюкзака), тактический отход и отхил при `< 40%` HP.
  - Режимы: `CompanionStance` (`FOLLOW` / `STAY` / `ASSIST`), кнопка в `CompanionMenuScreen` + строка `Food: X/20`, `/companion stance`, проверен `STAY` (не телепортировался при уходе игрока на 35 блоков) → `FOLLOW` → `ASSIST`.
  - Полная персистентность при перезаходе в мир: `uuid`, `name='Luna'`, `trust=35.5`, `food=18/20`, `stance=ASSIST`, надетая броня, `count=1`, 0 ошибок мода.
- **Ядровый 3D-алгоритм A* (`com.soulmate.ai.pathing` + `com.soulmate.core.pathing`):**
  - Стал основной навигационной системой во всех BT-узлах (`MoveToPosNode`, `FollowOwnerNode`, `ReturnToOwnerNode`, `FindFoodTask`).
  - В реальном клиенте проверены полосы препятствий: загон с закрытой калиткой (`open → pass → close behind`, `melons=2, gateClosed=true`), бедроковая комната с железной дверью и рычагом (`lever → iron door → mine emerald_block → deliver`), а также `/companion pathdebug` и метрики `AStar:` в `/companion debug`.
- **Реальный клиент Minecraft 26.3 (`.\gradlew.bat runClientGameTest`):**
  - Инициализация 5 веток BT (`survival`, `active_request`, `active_task`, `follow_owner`, `idle_look_around`), 3 приказов и 3 обработчиков «Попросить» через `soulmate_addon`.
  - Визуально проверены скриншоты обеих вкладок `CompanionMenuScreen`: `0001_stage3_orders_menu.png` (`[Orders]`) и `0002_stage4_ask_menu.png` (`[Ask]`) — кнопки и поля параметров строятся динамически из реестров без наложений.
  - `AskForItemRequest`: при отсутствии предмета (`minecraft:diamond`) вежливо отказал без зависания; при наличии 4 хлеба в сумке подошёл и отдал 2 владельцу (`ownerBread=2`, `bagBread=2`).
  - `AskForHelpRequest`: подбежал к владельцу (`distSq=2.83`) и корректно завершил прикрытие.
  - `AskToGatherRequest`: отработал мост `Request -> TaskQueue -> FindFoodTask`, доставив `beef=2`; проверена команда `/companion ask`.
  - Регрессия Этапов 1–3 и перезаход в мир (`count=1`, 0 ошибок мода в логах).

## Что осталось непроверенным / ограничения
- Сценарий `CoverOwnerNode` против реального враждебного моба (`Enemy` / `Zombie`) проверен на уровне кода (`CompanionWorldOps.assistOwnerAgainstHostiles`), но в реальном клиенте `AskForHelpRequest` тестировался в мирной зоне (без спавна врага) — добавить боевую проверку на Этапе 7.
- Прошлые ограничения Этапа 3 (спелые культуры/дикие животные в `FindFoodTask`, сценарий `SurvivalNode` с лавой/уроном, прямое открытие по ПКМ `mobInteract`) также запланированы на комплексную проверку Этапа 7.

## Следующий шаг
Переход к **Этапу 5** из `ROADMAP.md`: data-driven **ветка навыков (`SkillRegistry`, `SkillEventBus`, `SkillComponent`, `SkillModifierQuery`, `SkillTreeScreen`)**, прокачиваемая совместными действиями игрока и Друга и измеримо влияющая на BT-задачи.
