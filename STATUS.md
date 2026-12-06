# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-06  
**Текущий этап:** Этап 4 завершён → готов к переходу на **Этап 5**

---

## Прогресс по этапам

| Этап | Название | Статус | Проверено в реальной игре |
|---:|---|---|---|
| **0** | Разведка, каркас 26.3 Fabric и лаборатория | **Завершён** | Да (`runClient`, 0 ошибок мода) |
| **1** | Ядро BT + Thin Entity + Персистентность | **Завершён** | Да (`runClientGameTest` + JUnit 5) |
| **2** | Онбординг, Профиль, Пол, Свои голоса, Скины | **Завершён** | Да (`runClientGameTest` + скриншоты + хотфиксы) |
| **3** | Система приказов (`CompanionTaskRegistry`) + 3 действия | **Завершён** | Да (`runClientGameTest` + скриншот UI + 16 JUnit 5) |
| **4** | Функция «Попросить» (`RequestHandlerRegistry`) | **Завершён** | Да (`runClientGameTest` + скриншот вкладки Ask + 20 JUnit 5) |
| **5** | Ветка навыков (`SkillRegistry`, data-driven) | Не начат | — |
| **6** | Чат + легковесный ИИ + `IntentBridge` | Не начат | — |
| **7** | Оптимизация, аудит расширяемости, финализация | Не начат | — |

---

## Что реально проверено на Этапе 4
- **JUnit 5 (`.\gradlew.bat build`):** 20 тестов (включая 4 новых в `Stage4RequestsTest`: регистрация/клампинг/AI-схема `RequestHandlerRegistry`, отказ и передача предмета в `AskForItemRequest`, прерывание `ActiveTask` (300) приоритетной веткой `ActiveRequest` (200) с вызовом `onStop()` и `deltaTicks` в `CoverOwnerNode`, мост `AskToGatherRequest -> TaskQueue`).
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
