# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-13 (пост-`6c820db` глубокий аудит)  
**Текущий этап:** Этап 4 + **Мозг v2.5 / Харденинг (P0–P3)** завершены → переход на **Этап 5 (Хотфиксы аудита и Память Друга v3)**

---

## Прогресс по этапам

| Этап | Название | Статус | Проверено в реальной игре |
|---:|---|---|---|
| **0** | Разведка, каркас 26.3 Fabric и лаборатория | **Завершён** | Да (`runClient`, 0 ошибок мода) |
| **1** | Ядро BT + Thin Entity + Персистентность | **Завершён** | Да (`runClientGameTest` + JUnit 5) |
| **2** | Онбординг, Профиль, Пол, Свои голоса, Скины, FGM 5.0.0+ | **Завершён** | Да (`runClientGameTest` + скриншоты + реальный FGM JAR) |
| **3** | Система приказов (`CompanionTaskRegistry`) + 3 действия | **Завершён** | Да (`runClientGameTest` + скриншот UI) |
| **4** | Функция «Попросить» + Ядровый 3D A* + Плавание + **Мозг v2–v2.5 + Харденинг (P0–P3)** | **Завершён** | Да (`runClientGameTest` + **113 JUnit 5**) |
| **5** | **Хотфиксы аудита и Память Друга v3** (`WaypointGraphRouter`, `OwnerPreference`, `Relationship`, `SemanticFacts`, `MemoryConsolidatorRegistry`) | **Следующий** | — |
| **6** | **Полный модульный интерфейс и 32-слотовый `CompanionEquipmentMenu`** (`CompanionUiTabRegistry`, live-синхронизация, HUD) | Запланирован | — |
| **7** | Ветка навыков (`SkillRegistry`, data-driven, вкладка в UI Этапа 6) | Запланирован | — |
| **8** | Чат + легковесный ИИ + `IntentBridge` (вкладка в UI Этапа 6 + память Этапа 5) | Запланирован | — |
| **9** | Встроенный движок плавных анимаций (Clean-Room) | Запланирован | — |
| **10** | Полное допиливание Addon API v1.0, профилирование, публикация и финализация | Запланирован | — |

---

## Текущее состояние сборки и тестов (проверено 2026-12-13)
- `.\gradlew.bat test`: **PASS** (`BUILD SUCCESSFUL`, **113 JUnit 5 тестов** в 17 наборах, 0 ошибок).
- `ClientGameTest`: модульная сюита (`Stage1ClientGameTest`, `OrdersAndRequestsScenarios`, `NavigationAndSwimmingScenarios`, `BrainV2AndCombatScenarios`) проверялась на Этапе 4 / Brain v2.2–v2.5.

---

## Итоги глубокого аудита на коммите `6c820db` (открытые баги к закрытию на Этапе 5)

*(Полный разбор с файлами и строками зафиксирован в разделе 7 `ARCHITECTURE.md`)*

- **Мир и приваты:**
  - **[HIGH]** `WorldPerceptionService` (`findNearestCollectibleDrop`, `findSafeFoodTarget`) не фильтрует предметы через `WorldPermissionService.isSafeForPassivePickup`, из-за чего `FindFoodTask` и `CollectDropsNode` зацикливаются на чужом/посмертном/воронковом дропе.
  - **[HIGH]** Уточнение по прошлой записи: `UseBlockCallback` фактически **отсутствует** в `WorldPermissionService.canInteractBlock` — взаимодействие с дверями/калитками/рычагами пока проверяет только `mayInteract` и spawn protection.
- **Память v2:**
  - **[HIGH]** `MemoryStore`: `compactSummary()` не видит ленивые модули из `preservedRawData` после перезахода, а `encodeAll(forRespawn=true)` пропускает `persistAcrossRespawn = false` для неактивированных модулей.
  - **[HIGH]** Недоподключённые фичи: `WaypointMemory` не имеет прод-писателей/читателей, `LongTermMemory.favoredFoodId` только пишется (сэмплируется раз в 100 тиков и нигде не читается), тег `soulmate_gift` нигде не выставляется, `ReactionRuleRegistry` пуст (0 правил).
- **Жизненный цикл и сеть:**
  - **[HIGH]** Гонка `UploadSkinC2SPayload` vs `SaveProfileC2SPayload` в `OnboardingScreen` может вешать 30-секундный бэкофф на новый скин.
  - **[HIGH]** `WorldCompanionManager.onPlayerChangedDimension` и `applyProfileUpdate` обходят `autoSpawnOnJoin = false` при `record == null`.
  - **[HIGH]** `cancelOrders` и `onCompanionDied` не очищают `WorldCompanionManager.taskQueues` (возможен перезапуск отменённой/фатальной задачи).
  - **[MEDIUM-HIGH]** 6 C2S-хендлеров не вызывают `checkProtocolVersion`; `PlayCompanionVoiceS2CPayload` без `protocolVersion` и `canSend`; `broadcastProfileSync` шлёт всем `level.players()` вместо `PlayerLookup.tracking`; `VoicePackRegistry` мутируется без синхронизации после `freeze()`.
- **UI и Addon API (закрываются на Этапах 6 и 10):**
  - **[HIGH]** 27-слотовый `CompanionInventoryContainer` не даёт доступа к 5 слотам экипировки (`HEAD/CHEST/LEGS/FEET/OFFHAND`) и перекодирует весь `MemoryStore` в JSON на каждый клик.
  - **[MEDIUM-HIGH]** `CompanionMenuScreen`: дубль импорта `Identifier`, сброс `EditBox` при `rebuildWidgets()`, коллизия кнопок при ≥ 3 параметрах, не проверяются `requiredSkills`, статичная шапка.
  - **[MEDIUM-HIGH]** `api/`: 26 `@Deprecated` методов в `CompanionView`, write-only `SoulMateRegistries`, нет `try/catch` и cancellable pre-хуков в `SoulMateEvents`, нет клиентского entrypoint `soulmate_client_addon`.

## Что осталось непроверенным в живом клиенте (запланировано на регрессию Этапа 10)
- Боевой `CoverOwnerNode` / `AskForHelpRequest` против реального враждебного моба в `ClientGameTest`.
- Полная живая проверка `FindFoodTask` на созревших культурах, `SurvivalNode` на лаве/уроне и прямое открытие меню по ПКМ `mobInteract`.

## Следующий шаг
Старт **Этапа 5** из `ROADMAP.md` и `ARCHITECTURE.md`: закрытие P0/P1 хотфиксов аудита + завершение **Памяти Друга v3** (`MemoryStore` dirty-кэш, `MemoryConsolidatorRegistry`, `WaypointGraphRouter`, `OwnerPreferenceMemory`, `RelationshipMemory`, `SemanticFactMemory`, `MemoryQueryFacade`, 5 встроенных `ReactionRule`).
