# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-13 (Этап 6 завершён)  
**Текущий этап:** **Этап 6 (Полный модульный интерфейс, Круговое меню `[G]`, HUD `[H]` и 32-слотовый `CompanionEquipmentMenu`)** завершён (`122` JUnit 5 теста PASS) → переход на **Этап 7 (Data-Driven Ветка навыков)**

---

## Прогресс по этапам

| Этап | Название | Статус | Проверено в реальной игре |
|---:|---|---|---|
| **0** | Разведка, каркас 26.3 Fabric и лаборатория | **Завершён** | Да (`runClient`, 0 ошибок мода) |
| **1** | Ядро BT + Thin Entity + Персистентность | **Завершён** | Да (`runClientGameTest` + JUnit 5) |
| **2** | Онбординг, Профиль, Пол, Свои голоса, Скины, FGM 5.0.0+ | **Завершён** | Да (`runClientGameTest` + скриншоты + реальный FGM JAR) |
| **3** | Система приказов (`CompanionTaskRegistry`) + 3 действия | **Завершён** | Да (`runClientGameTest` + скриншот UI) |
| **4** | Функция «Попросить» + Ядровый 3D A* + Плавание + **Мозг v2–v2.5 + Харденинг (P0–P3)** | **Завершён** | Да (`runClientGameTest` + **113 JUnit 5**) |
| **5** | **Хотфиксы аудита и Память Друга v3** (`WaypointGraphRouter`, `OwnerPreference`, `Relationship`, `SemanticFacts`, `MemoryConsolidatorRegistry`) | **Завершён** | JUnit 5 (**119 тестов**, 0 ошибок) |
| **6** | **Полный модульный интерфейс и 32-слотовый `CompanionEquipmentMenu`** (`CompanionUiTabRegistry`, круговое меню `[G]`, HUD `[H]`, live-синхронизация) | **Завершён** | `.\gradlew.bat build` (**122 теста**, 0 ошибок) |
| **7** | Ветка навыков (`SkillRegistry`, data-driven, вкладка в UI Этапа 6) | **Следующий** | — |
| **8** | Чат + легковесный ИИ + `IntentBridge` (вкладка в UI Этапа 6 + память Этапа 5) | Запланирован | — |
| **9** | Встроенный движок плавных анимаций (Clean-Room) | Запланирован | — |
| **10** | Полное допиливание Addon API v1.0, профилирование, публикация и финализация | Запланирован | — |

---

## Текущее состояние сборки и тестов (проверено 2026-12-13)
- `.\gradlew.bat build`: **PASS** (`BUILD SUCCESSFUL`, **122 JUnit 5 теста** в 19 наборах, включая `Stage6UiAndEquipmentTest`, `Stage5MemoryV3AndFixesTest` и `LocalizationParityTest`, 0 ошибок).
- `ClientGameTest`: модульная сюита (`Stage1ClientGameTest`, `OrdersAndRequestsScenarios`, `NavigationAndSwimmingScenarios`, `BrainV2AndCombatScenarios`).

---

## Что выполнено на Этапе 6 (2026-12-13)
- **Модульное Главное меню (Вариант 1, без чата и спама приказов):** [CompanionMenuScreen](file:///d:/VibeCode%20Projects/MC%20mods/SoulMate/src/client/java/com/soulmate/client/screen/CompanionMenuScreen.java) переписан в тонкий хост вкладок (`CompanionUiTabRegistry`) с единой темой `SoulMateTheme` и плавными cubic ease-out анимациями; реализованы 4 вкладки (`OverviewUiTab`, `JournalUiTab`, `SkillsPlaceholderUiTab`, `AppearanceUiTab`).
- **Круговое меню приказов `[G]` и HUD `[H]`:** `CompanionRadialOrdersScreen` (`CompanionRadialActionRegistry`, 8 динамических секторов с плавным раскрытием и hover-расширением), `CompanionQuickParamScreen` для параметризованных приказов/просьб и `CompanionHudOverlay` (`CompanionHudWidgetRegistry`).
- **32-слотовый инвентарь и live-синхронизация:** `CompanionInventoryContainer` (6 слотов экипировки + 26 слотов рюкзака + `flushIfDirty()` при закрытии), `CompanionEquipmentMenu` + `CompanionEquipmentScreen` (переключатель `★ Личный подарок`), `CompanionUiSnapshot` + `CompanionUiSyncS2CPayload` (обновление раз в 20 тиков), `CompanionDataSectionRegistry` (`PROTOCOL_VERSION = 6`), хоткеи `[K]` / `[G]` / `[H]` и полная локализация `en_us`/`ru_ru`.

## Следующий шаг
Старт **Этапа 7** из `ROADMAP.md` и `ARCHITECTURE.md`: **Data-Driven Ветка навыков (`SkillRegistry`, `SkillEventBus`, `SkillComponent`, `SkillModifierQuery` + вкладка `SkillsUiTab` в UI Этапа 6)**.
