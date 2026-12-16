# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-14 (Глава 2 — Этапы 11–18 полностью завершены!)  
**Текущий статус:** **Все этапы Roadmap (0–18, Глава 1 + Глава 2 «Живой Друг»)** полностью реализованы, проверены `checkApiIsolation: PASS`, 100% паритетом `en_us`/`ru_ru`, 10 880-фразным NLU-корпусом и бенчмарком на 20 Друзей.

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
| **6** | **Полный модульный интерфейс и 32-слотовый `CompanionEquipmentMenu`** (`CompanionUiTabRegistry`, круговое меню `[G]`, HUD `[H]`, live-синхронизация) | **Завершён** | Да (`runClient` + `runClientGameTest` + JUnit 5) |
| **7** | **Data-Driven Ветка навыков** (`SkillRegistry`, `SkillEffectRegistry`, `SkillDatapackLoader`, `SkillComponent`, `SkillEventBus`, `SkillsUiTab`) | **Завершён** | `.\gradlew.bat build` (**126 тестов**, 0 ошибок) |
| **8** | **Чат + легковесный ИИ + `IntentBridge`** (`DialogueService`, `DialogueProviderRegistry`, `LocalLlmProvider`, `OpenAiCompatProvider`, `OfflineFallbackProvider`, `ChatUiTab`, `@<Имя>` / `/sm`) | **Завершён** | `.\gradlew.bat build` (**141 тест**, 0 ошибок) |
| **9** | **Встроенный движок плавных анимаций (Clean-Room)** (`ProceduralAnimationEngine`, `CompanionAnimState`, `CompanionAnimationClipRegistry`, JSON-клипы ресурс-паков) | **Завершён** | `.\gradlew.bat build` (**145 тестов**, 0 ошибок) |
| **10** | **Addon API v1.0, `checkApiIsolation`, `SoulMateEvents` v2, профилирование и финализация** | **Завершён** | `.\gradlew.bat build` (**150 тестов** + `checkApiIsolation`, 0 ошибок) |
| **11** | **Хотфиксы глобального аудита (#1–#9), чистка и `SoulMateConfig` v2** | **Завершён** | `.\gradlew.bat build` (**156 тестов** + `checkApiIsolation`, 0 ошибок) |
| **12** | **Память v4 — 12 эмоций, 4 оси характера, `PsycheUiTab`, `CompanionConfigScreen` и пагинация `[K]`** | **Завершён** | `.\gradlew.bat build` (**159 тестов** + `checkApiIsolation`, 0 ошибок) |
| **13** | **Мозг v3 (8 веток, наблюдательное обучение с нуля, проактивный кооп) + Дом v2 + Инспектор Дома + HUD-тост** | **Завершён** | `.\gradlew.bat build` (`Stage13BrainV3ProgressionAndHomeTest`, PASS) |
| **14** | **107 реакций на мир + 76 реакций на игрока (`ReactionArbiter`, 12 датапаков) + 3D-облачко мыслей + `[Реакции]`** | **Завершён** | `.\gradlew.bat build` (`Stage14ReactionsTest`, PASS) |
| **15** | **`IntentBridge` v2 — Композиционный NLU (10 880+ RU/EN фраз, 120+ целей, 4 тона × 12 эмоций) + `ChatUiTab` v2** | **Завершён** | `.\gradlew.bat build` (`Stage15NluCorpusTest`, 100% точность, `< 0.5 мс`) |
| **16** | **Clean-Room Студия анимаций (`tools/anim_studio/`), 4-слойный движок v2, 26 JSON-клипов, `/companion anim preview`** | **Завершён** | `.\gradlew.bat build` (`Stage16AnimationEngineV2Test`, PASS) |
| **17** | **12+ взаимодействий: 4 тактильных ЛКМ-действия + 8 мини-катсцен (`InteractionDirector`) + HUD-прицел** | **Завершён** | `.\gradlew.bat build` (`Stage17InteractionsTest`, PASS) |
| **18** | **Категоризированное круговое меню `[G]`, полноэкранное Дерево навыков `[J]`, паритет `en_us`/`ru_ru` и бенчмарк 20 Друзей** | **Завершён** | `.\gradlew.bat build` (`Stage18FinalAuditAndParityTest`, **177 тестов**, PASS) |

---

## Текущее состояние сборки и тестов (проверено 2026-12-14)
- `.\gradlew.bat build`: **PASS** (`BUILD SUCCESSFUL`, **177 JUnit 5 тестов** + `checkApiIsolation: PASS` + 100% паритет `en_us`/`ru_ru` + 10 880 NLU-фраз + 20-компаньонный бенчмарк).
- `ClientGameTest`: модульная сюита (`Stage1ClientGameTest`, `OrdersAndRequestsScenarios`, `NavigationAndSwimmingScenarios`, `BrainV2AndCombatScenarios`).

---

## Что выполнено на Этапе 7 (2026-12-13)
- **Data-Driven реестры и загрузчик датапаков:** `SkillRegistry` + `SkillEffectRegistry` + `SkillDatapackLoader` (`ResourceLoader.get(PackType.SERVER_DATA)`), 9 встроенных JSON-навыков в 3 ветках (`Добыча`, `Выживание`, `Защита`) в `data/soulmate/soulmate/skills/*.json` и 6 типов эффектов (`break_speed`, `move_speed`, `scan_radius`, `safe_drop_height`, `bonus_drop_chance`, `combat_damage`).
- **Персистентный `SkillComponent` и `SkillEventBus`:** хранится как `MemoryModule` (`soulmate:skills`, переживает сохранения/смерть/смену измерений без правки `CompanionRecord`); совместный XP начисляется за задачи, просьбы, добычу, урожай, защиту и совместные действия владельца рядом (`PlayerBlockBreakEvents.AFTER`, `ServerLivingEntityEvents.AFTER_DEATH`).
- **Реальные модификаторы и `requiredSkills`:** `SkillModifierQuery` реально подключён в скорости ломания блоков, скорости 3D A* навигации, безопасной высоте спрыгивания, радиусе сканирования, шансе бонусного дропа и уроне в бою; `CompanionEntity.issueOrder` проверяет `requiredSkills`.
- **UI и сеть (`PROTOCOL_VERSION = 7`):** `SkillEventBus.uiDataProvider()` синхронизирует дерево через `CompanionUiSnapshot.extraSections`, `UnlockSkillC2SPayload` открывает узлы по клику, `SkillsUiTab` заменил заглушку в `CompanionUiTabRegistry` без правки `CompanionMenuScreen`.

## Что выполнено на Этапе 8 (2026-12-14)
- **API и реестр диалогов (`com.soulmate.api.dialogue.*` + `DialogueProviderRegistry`):** 0 импортов внутренних пакетов (`DialogueProvider`, `DialogueContext`, `DialogueResponse`, `ActionIntent`, `DialogueToolSpec`, `DialogueTurn`), регистрация через `SoulMateRegistries#registerDialogueProvider`.
- **Асинхронный `DialogueService` и 3 провайдера:** daemon-пул (2 потока), таймауты (`aiTimeoutSeconds`), per-player rate-limit (`PacketRateLimiter.Category.DIALOGUE`) + in-flight guard, чистый `shutdown()` на `SERVER_STOPPED`; конфиг `aiMode` (`auto` | `local` | `api` | `offline`) в `SoulMateConfig`; `LocalLlmProvider` (Ollama/LM Studio/llama.cpp), `OpenAiCompatProvider` (ключ строго из `SOULMATE_API_KEY` или git-ignored `config/soulmate.secret`, никогда не логируется), `OfflineFallbackProvider` (RU/EN + память + команды).
- **`DialogueToolSchemaBuilder` и устойчивый `IntentBridge`:** авто-генерация Tool Schema из `CompanionTaskRegistry` и `RequestHandlerRegistry` с фильтрацией по открытым навыкам (Этап 7); парсинг обычного текста, JSON, markdown-JSON, битого/обрезанного JSON; валидация неизвестных действий, закрытых навыков и клампинг параметров через `TaskParamSpec`.
- **Память истории, чат-точки входа и UI (`PROTOCOL_VERSION = 8`):** `DialogueHistoryMemory` (`soulmate:dialogue_history`, персистентный `MemoryModule` + `CompanionUiDataProvider` `soulmate:chat`), перехват `@<Имя>` через `ServerMessageEvents.ALLOW_CHAT_MESSAGE`, команды `/sm <текст>`, `/companion say`, `/companion ai`, пакет `SendChatMessageC2SPayload` и подключаемая вкладка `ChatUiTab` в `CompanionUiTabRegistry` без правки `CompanionMenuScreen`.

## Что выполнено на Этапе 9 (2026-12-14)
- **Чистый движок процедурных и ключевых анимаций (`com.soulmate.core.anim.*`):** `AnimationBone`, `BoneTransform`, `PoseBuffer` (с анатомическим клампингом для исключения клиппинга с бронёй и женскими слоями), `CompanionAnimState` (экспоненциальное frame-rate-independent демпфирование *стойка ↔ ходьба ↔ присед ↔ плавание*, крен в поворотах, импульс мягкого приземления, плавный fade-in/out поз и жестов), `ProceduralAnimationEngine` (дыхание и каденс по `ExpressionMood`, наклон при разгоне, выразительные замахи по `state.swingAnimation`, слой `Posture` и слой `Gesture`).
- **Реестр клипов и ресурс-паки:** `CompanionAnimationClipRegistry` (6 встроенных клипов для `WAVE`, `CELEBRATE`, `SHRUG`, `INSPECT`, `POKE_AFK`, `DOUBLE_CROUCH`) + `CompanionAnimationClipLoader` (`ResourceLoader.get(PackType.CLIENT_RESOURCES)`, загрузка и переопределение из `assets/<namespace>/soulmate/animations/*.json` + эталонный `gesture_wave.json`).
- **Интеграция в рендер и 100% совместимость:** `CompanionModelAnimator` подключён в `CompanionModel.setupAnim` поверх `super.setupAnim`, параметры извлекаются в `CompanionEntityRenderer.extractRenderState` без новых сетевых пакетов; все 6 внешних слоёв, `HumanoidArmorLayer`, `BuiltinFemaleChestLayer`, `FemaleGenderCompatLayer` и Look-Before-Act сохраняют полную синхронизацию.

## Что выполнено на Этапе 10 (2026-12-14)
- **Очистка `CompanionView`:** удалены все 26 `@Deprecated`-методов; все вызовы в `src/main` и `src/test` переведены на суб-фасады (`body/motor/world/bag/social/mind/orders/skills`) с zero-allocation `NOOP`-синглтонами.
- **Публичный Addon API v1.0 (common + client):** `SoulMateApi`, `SoulMateApiVersion(1, 0, 0)`, read-only `RegistryView<T>` / `SoulMateRegistriesView`, клиентский entrypoint `"soulmate_client_addon"` (`SoulMateClientAddon` + `SoulMateClientRegistries` для вкладок, HUD, радиального колеса, визуальных слоёв и клипов анимаций).
- **`SoulMateEvents` v2:** `try/catch`-изоляция всех слушателей + cancellable pre-хуки `BEFORE_TASK_START`, `BEFORE_REQUEST_EVALUATE`, `BEFORE_DIALOGUE_TURN`.
- **CI-гарантии, публикация и релиз:** Gradle-задача `checkApiIsolation` (совместимая с Gradle 9 Configuration Cache, включена в `check`), `maven-publish` (`mavenJava`), `LICENSE` (MIT), метаданные `fabric.mod.json`, эталонный `SampleAddon` и бенчмарк на 20 Друзей в `Stage10AddonApiAndProfilingTest`.

## Итог
Все этапы Roadmap (**0–18**, Глава 1 и Глава 2 «Живой Друг») полностью реализованы и подтверждены автоматической сборкой и тестами.
