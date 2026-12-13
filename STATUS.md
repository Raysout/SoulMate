# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-13 (Этап 5 завершён)  
**Текущий этап:** **Этап 5 (Хотфиксы аудита и Память Друга v3)** завершён (`119` JUnit 5 тестов PASS) → переход на **Этап 6 (Полный модульный интерфейс и 32-слотовый `CompanionEquipmentMenu`)**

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
| **6** | **Полный модульный интерфейс и 32-слотовый `CompanionEquipmentMenu`** (`CompanionUiTabRegistry`, live-синхронизация, HUD) | **Следующий** | — |
| **7** | Ветка навыков (`SkillRegistry`, data-driven, вкладка в UI Этапа 6) | Запланирован | — |
| **8** | Чат + легковесный ИИ + `IntentBridge` (вкладка в UI Этапа 6 + память Этапа 5) | Запланирован | — |
| **9** | Встроенный движок плавных анимаций (Clean-Room) | Запланирован | — |
| **10** | Полное допиливание Addon API v1.0, профилирование, публикация и финализация | Запланирован | — |

---

## Текущее состояние сборки и тестов (проверено 2026-12-13)
- `.\gradlew.bat test`: **PASS** (`BUILD SUCCESSFUL`, **119 JUnit 5 тестов** в 18 наборах, включая `Stage5MemoryV3AndFixesTest` и `LocalizationParityTest`, 0 ошибок).
- `ClientGameTest`: модульная сюита (`Stage1ClientGameTest`, `OrdersAndRequestsScenarios`, `NavigationAndSwimmingScenarios`, `BrainV2AndCombatScenarios`).

---

## Что выполнено на Этапе 5 (2026-12-13)
- **Хотфиксы аудита (#1–#9):** `isSafeForPassivePickup` в `WorldPerceptionService`, `UseBlockCallback` в `WorldPermissionService`, `AsyncSkinManager` + `OnboardingScreen` защита от гонки скина, `autoSpawnOnJoin = false` при смене измерения и `applyProfileUpdate`, синхронная очистка `WorldCompanionManager.taskQueues` при отмене/смерти, единый `checkProtocolVersion` на всех C2S, `protocolVersion` + `canSend` в `PlayCompanionVoiceS2CPayload` (`PROTOCOL_VERSION = 5`), `PlayerLookup.tracking` в `broadcastProfileSync`, потокобезопасный `VoicePackRegistry`.
- **Память Друга v3:** `MemoryStore` (ленивая гидратация в `compactSummary()`/`exportAllFacts()`, eviction `preservedRawData` при респавне, O(1) `consumeDirty()` кэш), `MemoryConsolidatorRegistry` + `MemoryConsolidationPipeline` (`LandmarkConsolidator`, `SocialPreferenceConsolidator`), `WaypointMemory` v2 (миграция v0→v1 + рёбра) + `WaypointGraphRouter` в `CompanionNavigationService` + `/companion waypoint set|remove|list|goto`, `OwnerPreferenceMemory` (10t сэмплинг еды + приоритет в `CareForOwnerImpulse`), `RelationshipMemory`, `SemanticFactMemory`, `DefaultMemoryQueryFacade` (`mind.query()`), `ItemPolicy.setPersonalGift`, 5 `CoreReactionRules`.

## Оставшиеся открытые задачи (Этапы 6 и 10)
- **UI и инвентарь (Этап 6):** 32-слотовый `CompanionEquipmentMenu` (6 слотов экипировки + 26 рюкзака + `soulmate_gift` + dirty-сброс) и модульный `CompanionMenuScreen` (`CompanionUiTabRegistry`, `CompanionDataSectionRegistry`, `CompanionHudWidgetRegistry`, `ParamFormWidget`, 5 вкладок).
- **Addon API (Этап 10):** удаление 26 `@Deprecated` методов `CompanionView`, read-only `RegistryView<T>`, клиентский `soulmate_client_addon`, `try/catch` + cancellable pre-хуки `SoulMateEvents` v2.

## Что осталось непроверенным в живом клиенте (запланировано на регрессию Этапа 10)
- Боевой `CoverOwnerNode` / `AskForHelpRequest` против реального враждебного моба в `ClientGameTest`.
- Полная живая проверка `FindFoodTask` на созревших культурах, `SurvivalNode` на лаве/уроне и прямое открытие меню по ПКМ `mobInteract`.

## Следующий шаг
Старт **Этапа 6** из `ROADMAP.md` и `ARCHITECTURE.md`: **Полный модульный интерфейс и 32-слотовый `CompanionEquipmentMenu`**.
