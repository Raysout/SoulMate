# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-07  
**Текущий этап:** Этап 4 + **Мозг v2.2** полностью завершены и проверены → готов переход на **Этап 5 (Ветка навыков)** или дальнейшее развитие ядра

---

## Прогресс по этапам

| Этап | Название | Статус | Проверено в реальной игре |
|---:|---|---|---|
| **0** | Разведка, каркас 26.3 Fabric и лаборатория | **Завершён** | Да (`runClient`, 0 ошибок мода) |
| **1** | Ядро BT + Thin Entity + Персистентность | **Завершён** | Да (`runClientGameTest` + JUnit 5) |
| **2** | Онбординг, Профиль, Пол, Свои голоса, Скины, FGM 5.0.0+ | **Завершён** | Да (`runClientGameTest` + скриншоты + реальный FGM JAR) |
| **3** | Система приказов (`CompanionTaskRegistry`) + 3 действия | **Завершён** | Да (`runClientGameTest` + скриншот UI) |
| **4** | Функция «Попросить» + Ядровый 3D A* + Плавание + **Мозг v2 / v2.1 / v2.2** | **Завершён** | Да (`runClientGameTest` `2m 41s` + **82 JUnit 5**) |
| **5** | Ветка навыков (`SkillRegistry`, data-driven) | Не начат | — |
| **6** | Чат + легковесный ИИ + `IntentBridge` | Не начат | — |
| **7** | Встроенный движок плавных анимаций (Clean-Room), оптимизация, финализация | Запланирован | Записано в `ROADMAP.md` |

---

## Что реально проверено на Этапе 4 + Мозге v2 / v2.1 / v2.2
- **JUnit 5 (`.\gradlew.bat build`):** **82 теста** (`AStarPathfinderTest`, `CognitiveBrainTest`, `BehaviorTreeEngineTest`, `Stage2AppearanceTest`, `Stage3OrdersTest`, `Stage4RequestsTest`, `SoulMateSmokeTest`), 0 ошибок.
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
