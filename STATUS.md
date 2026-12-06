# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-06  
**Текущий этап:** Этап 3 завершён → готов к переходу на **Этап 4**

---

## Прогресс по этапам

| Этап | Название | Статус | Проверено в реальной игре |
|---:|---|---|---|
| **0** | Разведка, каркас 26.3 Fabric и лаборатория | **Завершён** | Да (`runClient`, 0 ошибок мода) |
| **1** | Ядро BT + Thin Entity + Персистентность | **Завершён** | Да (`runClientGameTest` + JUnit 5) |
| **2** | Онбординг, Профиль, Пол, Свои голоса, Скины | **Завершён** | Да (`runClientGameTest` + скриншоты + хотфиксы) |
| **3** | Система приказов (`CompanionTaskRegistry`) + 3 действия | **Завершён** | Да (`runClientGameTest` + скриншот UI + 16 JUnit 5) |
| **4** | Функция «Попросить» (`RequestHandlerRegistry`) | Не начат | — |
| **5** | Ветка навыков (`SkillRegistry`, data-driven) | Не начат | — |
| **6** | Чат + легковесный ИИ + `IntentBridge` | Не начат | — |
| **7** | Оптимизация, аудит расширяемости, финализация | Не начат | — |

---

## Что реально проверено на Этапе 3
- **JUnit 5 (`.\gradlew.bat build`):** 16 тестов (включая 5 новых в `Stage3OrdersTest`: `CompanionTaskRegistry` + клампинг параметров + AI Tool Schema, точный обход объёма `BudgetedScanCursor`, `BreakBlockNode` с `deltaTicks` и сбросом трещин в `onStop()`, динамическая сборка и отмена в `ActiveTaskBranchNode`, FIFO-очередь `TaskQueueComponent`).
- **Реальный клиент Minecraft 26.3 (`.\gradlew.bat runClientGameTest`):**
  - Инициализация 4 веток BT (`survival`, `active_task`, `follow_owner`, `idle_look_around`), 1 сенсора и 3 приказов через `soulmate_addon`.
  - Открытие `CompanionMenuScreen` по `/companion menu` — визуально проверено по скриншоту `0001_stage3_orders_menu.png` (все 3 приказа и поля параметров построены динамически из `CompanionTaskRegistry`).
  - `ChopWoodTask`: срубил 2 естественных бревна, передал игроку (`ownerLogs=2`), деревянная постройка игрока без естественной листвы осталась целой (`houseIntact=true`).
  - `FindFoodTask`: собрал и передал игроку 3 яблока (`ownerApples=3`).
  - `MineBlocksTask`: авто-экипировал железную кирку, добыл 2 блока `minecraft:stone` и передал 2 булыжника (`ownerCobble=2`).
  - `CancelTask`: мгновенно отменил активный приказ и освободил BT.
  - Регрессия Этапов 1–2 и перезаход в сейв: `uuid`, профиль `Luna` сохраняются, `count=1`, 0 ошибок мода в логах.

## Что осталось непроверенным / ограничения
- В `ClientGameTest` для `FindFoodTask` проверен приоритет #1 (выпавшая еда); сбор спелых культур с посадкой (приоритет #2) и охота на диких животных без заборов (приоритет #3) реализованы в `CompanionWorldOps`, но ещё не проверялись отдельными сценариями в GameTest.
- Ветка `SurvivalNode` (побег из лавы / поедание еды при низком HP) реализована и зарегистрирована (приоритет 100), но требует отдельного сценария проверки уроном/лавой на Этапе 7.
- Открытие `CompanionMenuScreen` по ПКМ по Другу (`mobInteract`) реализовано на сервере с проверкой владельца; в GameTest проверялось через `/companion menu`.

## Следующий шаг
Переход к **Этапу 4** из `ROADMAP.md`: система мягких контекстных просьб **«Попросить» (`RequestHandlerRegistry`)**, 3 эталонных сценария (`AskForItemRequest`, `AskForHelpRequest`, `AskToGatherRequest`), приоритетная ветка `ActiveRequest` (приоритет 200), вкладка «Попросить» в `CompanionMenuScreen` и дополнение `EXTENDING.md`.
