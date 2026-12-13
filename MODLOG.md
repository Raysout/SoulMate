# MODLOG — Технический журнал SoulMate

## 2026-12-06 — Этап 0: Разведка (Recon) и каркас проекта Minecraft 26.3 Fabric

### Окружение и подтверждённые версии
- **ОС:** Windows (x64), PowerShell 5.1.
- **Системный Java по умолчанию в PATH:** `21.0.12` (не подходит для Gradle 9 / MC 26.3).
- **Установленные JDK 25 на машине:**
  - `%USERPROFILE%\.jdks\jdk-25.0.5.1+2` (OpenJDK 25.0.5.1+2 LTS — используется для сборок через `JAVA_HOME`).
  - `%USERPROFILE%\.jdks\temurin-25.0.4` (Temurin 25.0.4+7 LTS).
  - *Важно:* пути JDK не хардкодим в `gradle.properties` (правило `no-credentials-leak`); передаём `JAVA_HOME` при запуске `.\gradlew.bat`.
- **Инструменты `universal-modder`:** `um.exe` доступен в PATH (`%USERPROFILE%\.local\bin\um.exe`).
- **Целевой стек (подтверждено по Fabric Meta, Maven и `FabricMC/fabric-example-mod` ветке `26.3`):**
  - Minecraft: `26.3` (stable, unobfuscated Mojang names)
  - Fabric Loader: `0.20.1` (stable)
  - Fabric API: `0.169.0+26.3`
  - Fabric Loom: `1.19.7` (`net.fabricmc.fabric-loom`, без блока `mappings`, `implementation` вместо `modImplementation`, `jar` вместо `remapJar`)
  - Gradle Wrapper: `9.8.2`
  - JUnit Jupiter: `5.12.2` (`useJUnitPlatform()`)
- **Изолированная лаборатория:** `./gradlew runClient` со своей папкой `run/` (в `.gitignore`). Пользовательский лаунчер/сейвы не затрагивались, бэкап внешних папок не требовался.

### Подтверждённые факты и ловушки Minecraft 26.3 (из KB и реального запуска)
1. **Класс namespace-идентификатора:** `net.minecraft.resources.Identifier` (`Identifier.fromNamespaceAndPath(MOD_ID, path)`). Проверено компиляцией и запуском в 26.3.
2. **Разделение окружений на уровне компиляции:** включено `loom { splitEnvironmentSourceSets() }` (`src/main` — common, `src/client` — строго client). Общий код физически не может импортировать `net.minecraft.client.*`.
3. **Графический бэкенд на данной машине:** Minecraft 26.3 (LWJGL 3.4.3 / SDL 3.4.14) автоматически выбирает **OpenGL 3.3** на `Intel(R) UHD Graphics` (Vulkan `dynamicRendering`/`synchronization2` не поддерживаются этим iGPU). Учитывать при разработке рендер-слоёв на Этапе 2.
4. **Из KB (`techniques/fabric-mod-for-26-x-without-mappings.md`):**
   - Константы типов сущностей перенесены в `EntityTypes` (с 26.2+).
   - `JOIN` event в Fabric срабатывает до полной регистрации игрока в списке сервера — откладывать спавн/Onboarding UI на ~10 тиков.
   - `Screen` получает `minecraft` и `font` уже в конструкторе; `ScrollableLayout.setMaxHeight` вызывать только после `scroll.arrangeElements()`.
5. **Полезные модули в Fabric API `0.169.0+26.3` (подтверждены в `latest.log`):**
   - `fabric-data-attachment-api-v1`, `fabric-entity-events-v1`, `fabric-networking-api-v1`, `fabric-mod-protocol-api-v1`, `fabric-command-api-v2`, `fabric-screen-api-v1`, `fabric-sound-api-v1`, `fabric-gametest-api-v1`, `fabric-client-gametest-api-v1`.

### Проверки Этапа 0
- `.\gradlew.bat build --no-daemon`: `BUILD SUCCESSFUL` (компиляция `main`, `client`, сборка `jar`, юнит-тест `SoulMateSmokeTest`).
- `.\gradlew.bat runClient --no-daemon`: клиент Minecraft 26.3 успешно запустился, загрузил 53 мода включая `soulmate 0.1.0`, в `run/logs/latest.log` зафиксированы строки:
  - `SoulMate (soulmate) common entrypoint initialized on Minecraft 26.3.`
  - `SoulMate (soulmate) client entrypoint initialized.`
  - 0 ошибок мода (только штатные dev-клиентские 401/JWT ошибки Authlib/Realms для оффлайн-профиля `Player371`).
- Остановка процесса: завершён по точному PID дерева (`taskkill /PID <pid> /T /F`), без зависших процессов.

### Выбранный маршрут
- **Loader API (Fabric 26.3)** + датапаки/теги + собственный Addon API (`soulmate_addon`), минимальное или нулевое использование Mixin там, где хватает Fabric API.

### Следующий шаг
- **Этап 1:** Ядро BT + `Blackboard` + `BehaviorBranchRegistry` + `SoulMateAddon` / `SoulMateRegistries` + тонкая `CompanionEntity` + `WorldCompanionManager` (с задержкой 10 тиков после `JOIN`, защитой от дублей в выгруженных чанках) + `/companion debug` и `/companion recall`.

---

## 2026-12-06 — Этап 1: Ядро BT + Thin Entity + Персистентность + Client GameTest

### Подтверждённые API Minecraft 26.3 / Fabric API `0.169.0+26.3` (через `javap`)
- `ServerLevel.getDataStorage()` возвращает `net.minecraft.world.level.storage.SavedDataStorage` (переименован из `DimensionDataStorage`).
- `SavedDataType` принимает `(Identifier id, Supplier<T> constructor, Codec<T> codec, DataFixTypes dataFixType)` — `dataFixType` не должен быть `null` (используем `DataFixTypes.SAVED_DATA_COMMAND_STORAGE`).
- `EntityType.Builder.build(ResourceKey<EntityType<?>>)` требует `ResourceKey`.
- `Mob.customServerAiStep(ServerLevel)` принимает `ServerLevel`; `addAdditionalSaveData(ValueOutput)` / `readAdditionalSaveData(ValueInput)` используют `ValueOutput`/`ValueInput` с `store`/`read` (`Codec`) и `putInt`/`getIntOr`.
- `ServerLevel.getEntityInAnyDimension(UUID)` позволяет находить загруженную сущность компаньона во всех измерениях.
- `ServerEntityWorldChangeEvents` переименован в `ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL` в Fabric API 26.3 (`fabric-entity-events-v1`).
- `PlayerModel` переехал в `net.minecraft.client.model.player.PlayerModel` (использует `AvatarRenderState`). На Этапе 1 для базового рендера использован `HumanoidMobRenderer` + `HumanoidModel<HumanoidRenderState>` + `ModelLayers.PLAYER`.
- `EntityRendererRegistry.register(...)` компилируется с deprecation-предупреждением в 26.3 (на Этапе 2 проверить замену при расширении рендерера).
- Встроен `fabric-client-gametest-api-v1` через `fabricApi { configureTests { createSourceSet = true; enableClientGameTests = true; eula = true } }` (`src/gametest`, задача `.\gradlew.bat runClientGameTest`).

### Что реализовано и проверено
- **Чистый публичный API (`com.soulmate.api.*`):** `CompanionView`, `SoulMateAddon`, `SoulMateRegistries`, `SoulMateEvents`, `BtNode`, `BtStatus`, `BtContext`, `BtBlackboard`, `MemoryKey<T>`, `BehaviorBranch`, `CompanionSensor` (ноль ссылок на `core/` и `client/`).
- **Ядро BT (`com.soulmate.ai.bt.*`):** `Blackboard` (типобезопасный + TTL), `BtDebugger`, `BehaviorTreeRunner` (адаптивный LOD 4/12 тиков + точный `deltaTicks`), 4 композита (`SequenceNode`, `SelectorNode`, `ParallelNode`, `PrioritySelectorNode` с `onStop()` при прерывании), 5 декораторов (`CooldownNode`, `TimeoutNode`, `ConditionGuardNode`, `InverterNode`, `RepeatUntilNode`), `RootCompanionTreeFactory`.
- **Тонкая сущность и персистентность (`com.soulmate.core.*`):** `CompanionEntity`, `CompanionEntityView`, `SoulMateEntities`, `CompanionRecord`, `WorldCompanionManager` (отложенный спавн на 10 тиков после `JOIN`, `generationId` против дублей при выгруженных чанках, смена измерения, авто-возрождение при гибели), `ServerTaskScheduler`, `SoulMateCoreAddon` (dogfooding через `soulmate_addon`), `CompanionEntityRenderer`.
- **Команды:** `/companion debug` и `/companion recall`.
- **Проверки:**
  - JUnit 5 (`BehaviorTreeEngineTest` + `SoulMateSmokeTest`): 7 тестов — **пройдены**.
  - Реальный клиент `.\gradlew.bat runClientGameTest`: **BUILD SUCCESSFUL** — проверены создание мира, 10-тиковый авто-спавн, работа BT + `Blackboard`, `/companion debug`, следование (`distSq` снизился с `64.01` до `3.55` и переключился обратно в `idle_look_around`), `/companion recall`, сохранение и перезаход в мир (тот же UUID `gen 1`, `count=1`, 0 дубликатов), 0 ошибок мода в логах, просмотрен скриншот `0000_stage1_companion_in_world.png`.

---

## 2026-12-06 — Этап 2: Онбординг, Профиль, Пол, Свои Голоса и Система Скинов

### Важные находки и ловушки Minecraft 26.3 (проверены в живой игре)
1. **Перехват `AvatarRenderState` в `EntityRenderDispatcher` (КРИТИЧНО):**
   - В Minecraft 26.3 `EntityRenderDispatcher.getRenderer(EntityRenderState)` перехватывает любой `state instanceof AvatarRenderState` и направляет рендер в ванильный `AvatarRenderer` (что игнорирует кастомный рендерер, скины и слои и рисует широкого Стива!).
   - **Решение:** `CompanionRenderState` наследует `HumanoidRenderState`, а `CompanionModel` наследует `HumanoidModel<CompanionRenderState>` с запечёнными слоями `ModelLayers.PLAYER` и `ModelLayers.PLAYER_SLIM` (они уже содержат все 6 дочерних внешних слоёв `hat`, `jacket`, `left_sleeve`, `right_sleeve`, `left_pants`, `right_pants`).
2. **Экраны в Minecraft 26.3:**
   - `Minecraft.setScreen(...)` / `Minecraft.screen` перенесены в `Minecraft.gui.setScreen(Screen)` и `Minecraft.gui.screen()`.
   - `Screen.render(GuiGraphics, ...)` переименован в `Screen.extractRenderState(GuiGraphicsExtractor, int, int, float)` с методами `graphics.centeredText(...)`, `graphics.text(...)`.
3. **Слои рендера в 26.3:** `RenderLayer.submit` принимает `SubmitNodeCollector`, а `ModelPart` отправляется через `submitNodeCollector.submitModelPart(part, poseStack, RenderTypes.entityTranslucent(tex), packedLight, overlay, null)`.
4. **Найденный и исправленный баг на скриншоте:** `applyProfileUpdate()` изначально вызывал `ensureCompanionForPlayer()`, который отправлял повторный `OpenOnboardingS2CPayload` до сохранения `configured = true`. Вынесено в отдельный `onPlayerJoinDelayed(ServerPlayer)`.

### Что реализовано и проверено
- **Синтезированные mono `.ogg` голоса + система пользовательских голосов:**
  - 10 синтезированных mono OGG Vorbis файлов (`male`/`female` × `greeting`, `agree`, `task_done`, `decline`, `hurt`) + `sounds.json` + `en_us.json` / `ru_ru.json`.
  - `CustomVoicePackLoader` сканирует `config/soulmate/voices/<pack_id>/` (+ генерирует `README.txt` с инструкцией); клиентский `CustomVoiceAudioPlayer` декодирует пользовательские `.ogg` в фоновом потоке через `JOrbisAudioStream` и проигрывает в 3D через OpenAL (с авто-фоллбеком на `SoundEvent`).
  - Кнопка `Reload` прямо в `OnboardingScreen` и команда `/companion voices` позволяют подхватывать новые голоса без перезапуска игры.
- **Профиль, сеть и скины:**
  - `ProfileComponent` (сохраняется в сущности и в `CompanionRecord` для переживания гибели/релоада), 7 версионированных пакетов (`PROTOCOL_VERSION = 1`), клиентский кэш `SYNCED_PROFILES`, проверка прав владельца на сервере.
  - `SkinValidator` (PNG-сигнатура, лимит диска 256 КБ, пережатие/лимит сети ≤ 24 КБ, авто-конвертация `64×32` → `64×64`, детекция `WIDE`/`SLIM`, SHA-256), `ServerSkinStorage` (`<world>/soulmate/skins/`), `AsyncSkinManager` (асинхронная загрузка файлов/ников, регистрация `DynamicTexture` на рендер-потоке).
- **Рендер и женская модель:**
  - `CompanionEntityRenderer` + `CompanionModel` (wide + slim + все 6 внешних слоёв), `CompanionVisualLayerRegistry`, `BuiltinFemaleChestLayer` (UV с торса и куртки скина, скрытие под нагрудником), изолированный `compat/gender/WildfireGenderCompat` + `FemaleGenderCompatLayer`.
- **Проверки:**
  - JUnit 5: 11 тестов (`Stage2AppearanceTest`, `BehaviorTreeEngineTest`, `SoulMateSmokeTest`) — **пройдены**.
  - Реальный клиент `.\gradlew.bat runClientGameTest`: **BUILD SUCCESSFUL**, 0 ошибок мода; просмотрены оба скриншота (`0000_stage2_onboarding_screen.png` и `0001_stage2_female_custom_skin.png`) — подтверждены UI, кнопка `Reload`, кастомный `64×64` slim-скин, внешние слои шапки и куртки, женский слой груди, пользовательский голос и сохранение профиля после перезахода в мир (без повторного открытия Onboarding UI).

---

## 2026-12-06 — Хотфикс после живого теста (видео пользователя)

### Найденные и исправленные баги
1. **Замирание при следовании (`FollowOwnerNode` / `CompanionEntityView`):**
   - Причина: каждые 4 тика `FollowOwnerNode` вызывал `navigateTo(ownerX, ownerY, ownerZ)` по сырым координатам; когда игрок прыгал/летел над снегом, `GroundPathNavigation` пытался строить путь к блоку воздуха и останавливался, а частый сброс пути заставлял сущность подёргиваться.
   - Фикс: добавлен `CompanionView.navigateToOwner(double)` (на земле используется `moveTo(owner)`, в воздухе — проекция вниз до ближайшего твёрдого блока без аллокаций через `MutableBlockPos`), троттлинг перестроения пути (10 тиков / сдвиг цели ≥ 1.5 блока), ускорение догоняния (`1.22`), `FOLLOW_RANGE = 48.0`, `setCanFloat(true)` и авто-телепорт при невозможности построить путь дольше 40 тиков на дистанции > 12 блоков.
2. **Горизонтальное смещение текстуры на 1 пиксель в `BuiltinFemaleChestLayer`:**
   - Причина: при `width = 7, depth = 2` и `texOffs(19, 20)` передняя грань читала `u = 21..28` вместо `20..28`, смещая галстук/рубашку на 1 пиксель вправо.
   - Фикс: `width = 8`, `texOffs(18, 19)` и `texOffs(18, 35)` с `CubeDeformation(-0.02f)` / `0.23f` — передняя грань ложится ровно `1:1` на `u = 20..28`.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL`, свежий jar в `build/libs/soulmate-0.1.0.jar`.

### Хотфикс #2: Тряска тела влево-вправо при беге (`LookControl` vs `MoveControl`)
- **Причина:** `FollowOwnerNode` вызывал `view.lookAt(owner)` на каждом 4-м тике (LOD BT), тогда как `LookControl.lookAtCooldown` истекает через 2 тика — в итоге `LookControl` и `MoveControl` боролись за поворот тела на 5 Hz, пока Друг бежал за игроком.
- **Фикс:** убран `view.lookAt(...)` из `FollowOwnerNode` во время навигации; в `CompanionEntity` добавлен `setSmoothLookTarget` / `clearLookTarget`, плавно питающий `LookControl` каждый серверный тик только когда Друг стоит (и немедленно отключающийся при старте движения).
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL`, 0 ошибок.

---

## 2026-12-06 — Этап 3: Расширяемая система приказов (`CompanionTaskRegistry`) и 3 эталонных действия

### Подтверждённые API Minecraft 26.3
- `Mob.swing(InteractionHand, SwingAnimation.DEFAULT)` (в 26.3 добавлен `net.minecraft.world.item.component.SwingAnimation`).
- `Block.dropResources(state, level, pos, blockEntity, entity, tool)` + `level.destroyBlockProgress(entityId, pos, stage)` (0..9, `-1` сброс) + `tool.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND)`.
- `ItemStack.OPTIONAL_CODEC.listOf()` используется для персистентного 27-слотового `InventoryComponent` через `ValueOutput`/`ValueInput`.

### Что реализовано и проверено
- **Инвентарь и очередь приказов:** `InventoryComponent` (27 слотов, подбор лута, авто-экипировка лучшего инструмента, поедание еды, передача собранных ресурсов владельцу без отдачи инструментов) и `TaskQueueComponent`.
- **Registry-First API приказов:** `CompanionTaskDefinition`, `TaskParamSpec`, `TaskInstance`, `CompanionTaskRegistry` (BT-поддерево + UI + навыки + `buildAiToolSchemaSummary()`).
- **Бюджетный сканер и переиспользуемые листья BT:**
  - `BudgetedScanCursor` (сканирование расширяющимися кольцами Чебышёва от ближайших к дальним, от `dy = 0, +1, -1...`) + `BudgetedBlockScanner` (бюджет 192 блока/тик BT, `MutableBlockPos`, анти-грифинг `isNaturalTreeLog`, матчинг блоков и `#тегов`).
  - Атомарные листья: `MoveToPosNode`, `BreakBlockNode` (честный прогресс по `deltaTicks`, трещины, проверка тира инструмента, сброс в `onStop()`), `PickupNearbyItemsNode`, `ReturnToOwnerNode`, `DepositOrOfferItemsNode`.
  - Ветки: `SurvivalNode` (100) и `ActiveTaskBranchNode` (300).
- **3 независимых действия в `feature/tasks/`:** `ChopWoodTask` (`soulmate:chop_wood`), `FindFoodTask` (`soulmate:find_food`), `MineBlocksTask` (`soulmate:mine_blocks`) + тег `data/soulmate/tags/item/companion_edible.json`.
- **Динамический UI, сеть, команды и документация:** `CompanionMenuScreen` (ПКМ по Другу / `/companion menu`, полностью строится из `CompanionTaskRegistry`), пакеты `open_menu`, `issue_task`, `cancel_task`, команды `/companion menu`, `/companion task`, `/companion cancel`, создан `EXTENDING.md`.
- **Проверки:**
  - JUnit 5: 16 тестов (`Stage3OrdersTest`, `Stage2AppearanceTest`, `BehaviorTreeEngineTest`, `SoulMateSmokeTest`) — **пройдены**.
  - Реальный клиент `.\gradlew.bat runClientGameTest`: **BUILD SUCCESSFUL**, 0 ошибок мода:
    - Визуально проверен скриншот `0001_stage3_orders_menu.png` (`CompanionMenuScreen`).
    - `ChopWoodTask`: срубил 2 естественных бревна и передал игроку (`ownerLogs=2`), при этом деревянная стена игрока без листвы осталась нетронутой (`houseIntact=true`).
    - `FindFoodTask`: собрал и передал 3 яблока (`ownerApples=3`).
    - `MineBlocksTask`: авто-экипировал железную кирку, добыл 2 камня и передал 2 булыжника (`ownerCobble=2`).
    - `CancelTask`: чисто остановил активный приказ; полная регрессия Этапов 1–3 и перезаход в мир пройдены без дублей.

---

## 2026-12-06 — Этап 4: Функция «Попросить» (`RequestHandlerRegistry` + приоритетная ветка `ActiveRequest`)

### Что реализовано и проверено
- **Публичный API (`com.soulmate.api.request.*`):** `CompanionRequestHandler`, `RequestContext`, `RequestInstance`, `RequestResult` (`FULFILLED` / `ACCEPTED_ASYNC` / `DECLINED` + голосовое событие и подсказка `suggestedTaskId`), `ActiveRequest`, событие `SoulMateEvents.onRequestHandled` и регистрация через `SoulMateRegistries.registerRequestHandler(...)`.
- **Реестр и очередь:** `RequestHandlerRegistry` (с `buildAiRequestSchemaSummary()` для Этапа 6) и `RequestQueueComponent` (эфемерное состояние активной просьбы, чисто сбрасывается при перезаходе/отмене).
- **Приоритетная ветка BT и атомарные листья:**
  - `ActiveRequestBranchNode` зарегистрирован в `BehaviorBranchRegistry` с приоритетом `200` (`soulmate:active_request`), корректно прерывая `ActiveTask` (`300`) с вызовом `onStop()` и возобновляя приказ после завершения просьбы.
  - Переиспользуемые листья `GiveRequestedItemNode` и `CoverOwnerNode` (использует реальное `deltaTicks` и защиту владельца `CompanionWorldOps.assistOwnerAgainstHostiles` от враждебных мобов `Enemy` / атакующих владельца).
- **3 эталонных обработчика в `feature/requests/` (dogfooding через `SoulMateCoreAddon`):**
  - `AskForItemRequest` (`soulmate:ask_for_item`) — проверка инвентаря по `food`/`wood`/`any`/ID/`#тегу`, подход и передача предметов либо вежливый отказ с предложением добыть.
  - `AskForHelpRequest` (`soulmate:ask_for_help`) — срочный подход и прикрытие владельца рядом на приоритете `200`.
  - `AskToGatherRequest` (`soulmate:ask_to_gather`) — чистый мост `Request -> TaskQueue` без дублирования логики добычи.
- **UI, сеть и команды:** вкладка **`Ask`** в `CompanionMenuScreen` (динамически строится из `RequestHandlerRegistry`, 0 захардкоженных кнопок), C2S-пакет `SubmitRequestC2SPayload` (`soulmate:submit_request`) с проверкой владельца, команда `/companion ask <requestId> [arg1] [arg2]`, расширение `/companion debug` и раздел рецептов в `EXTENDING.md`.
- **Проверки:**
  - JUnit 5: **20 тестов** (`Stage4RequestsTest` + регрессия Этапов 0–3) — **пройдены** (включая проверку прерывания `ActiveTask` приоритетом `200` с `onStop()` и возобновлением приказа).
  - Реальный клиент `.\gradlew.bat runClientGameTest`: **BUILD SUCCESSFUL**, 0 ошибок мода:
    - Визуально проверены оба скриншота меню (`0001_stage3_orders_menu.png` и `0002_stage4_ask_menu.png`) — вкладки `[Orders]` и `[Ask]`, все 3 просьбы и их поля параметров отрисованы чисто, без наложений.
    - `AskForItemRequest`: при отсутствии `minecraft:diamond` вежливо отказал без зависания; при наличии хлеба подошёл и передал `ownerBread=2` (в сумке осталось `bagBread=2`).
    - `AskForHelpRequest`: подбежал к владельцу (`distSq=2.83`) и чисто завершил прикрытие по `deltaTicks`.
    - `AskToGatherRequest`: успешно сработал мост `Request -> TaskQueue -> FindFoodTask` и доставил `beef=2`; проверена команда `/companion ask`.
    - Полная регрессия Этапов 1–4 и перезаход в мир (`count=1`) — 0 ошибок мода.

### Хотфикс #3: Верхние брёвна деревьев и угол наклона головы (`getMaxHeadXRot` / `eyeY` / `resolveWalkableTarget`)
- **Причина (по отчёту пользователя):**
  1. `Mob.getMaxHeadXRot()` по умолчанию ограничен `40°`, плюс `setLookAt(..., 30.0f)` не позволял Другу поднять голову вверх к верхним брёвнам (`65–80°`).
  2. `MoveToPosNode` считал досягаемость от ног (`view.y()`) вместо уровня глаз (`eyeY()`) и передавал `GroundPathNavigation` воздушный `target.y`, из-за чего Друг останавливался у ствола и ждал таймаута.
  3. При столкновении с реально недосягаемыми верхушками гигантских деревьев задача не помечала их в список пропусков.
- **Фикс:** `CompanionEntity.getMaxHeadXRot() = 85` и `setLookAt(..., 24.0f, 85.0f)`; `CompanionView.eyeY()` + расчёт досягаемости `MoveToPosNode` от глаз (`4.6` блока) + ранний выход при остановке под недосягаемым блоком; `CompanionWorldOps.resolveWalkableTarget` (проекция возвышенных блоков на землю под/возле ствола); `unreachableLogs`/`unreachableBlocks` в `ChopWoodTask` и `MineBlocksTask`.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (21 JUnit 5 тест, реальный клиент с деревом высотой 5 блоков `dy=+0..+4` полностью срубил верхушку и доставил брёвна, 0 ошибок).

### Хотфикс #4: Запрет добычи блоков сквозь дёрн/стены (Anti-Xray + Line-of-Sight raycast)
- **Причина (по отчёту пользователя):** `MineBlocksTask` выбирал закопанные блоки (например, `minecraft:dirt` под `minecraft:grass_block`), а `MoveToPosNode` / `BreakBlockNode` не проверяли прямую видимость от глаз Друга.
- **Фикс:** добавлены `CompanionWorldOps.isBlockExposed(...)` (в `stepScanTargetBlock` выбираются только блоки с хотя бы одной открытой гранью) и `CompanionWorldOps.hasLineOfSightToBlock(...)` (честный `level.clip` raycast от глаз к центру и открытым граням блока), обязательные в `MoveToPosNode` и `BreakBlockNode` (для `ChopWoodTask` допускается прохождение луча через `#minecraft:leaves`).
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (22 JUnit 5 теста; в реальном клиенте тест `MineBlocks(minecraft:dirt, 1)` добыл открытую землю и оставил закопанную землю под `grass_block` нетронутой).

### Хотфикс #5: Анти-застревание `FindFoodTask` (курица над пещерой / недосягаемые цели)
- **Причина (по отчёту пользователя):** `CompanionWorldOps.findSafeFoodTarget` не проверял навигационную достижимость цели, `MoveToPosNode` не отслеживал физическое застревание на месте, а `FindFoodTask` при `gained == 0` бесконечно перевыбирал одну и ту же недосягаемую курицу.
- **Фикс:** добавлена проверка пути `CompanionWorldOps.isPathReachable(...)` для всех 3 приоритетов `findSafeFoodTarget`; добавлен watchdog прогресса движения в `MoveToPosNode` (`36` тиков без сдвига `>= 0.25` блока → быстрый `FAILURE`); в `FindFoodTask` добавлены счётчик `MAX_CONSECUTIVE_FAILURES = 3` и корректный выход по `MAX_TASK_TICKS` даже при `gained == 0`.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (23 JUnit 5 теста; в реальном клиенте сценарий с курицей на каменной крыше `y+5` над Другом чисто вышел без зависания).

### Хотфикс #6: Пассивный подбор предметов + кнопка `Inventory` (27-слотовый инвентарь Друга)
- **Причина (по отчёту пользователя):** Друг подбирал предметы только внутри `PickupNearbyItemsNode` / `FindFoodTask`, но не подбирал брошенные игроком предметы рядом, а отдельного экрана просмотра/передачи вещей в инвентарь Друга не было.
- **Фикс / фича:**
  - `CompanionEntity.customServerAiStep`: лёгкий пассивный подбор (раз в `8` тиков, радиус `1.8` блока, `respectPickupDelay = true`) с ванильной анимацией `entity.take(...)`, звуком `ITEM_PICKUP` и защитой от обратного подбора предметов, сброшенных самим Другом владельцу.
  - `CompanionInventoryContainer` (`ChestMenu.threeRows`, 27 слотов: слот 1 = живая рука `EquipmentSlot.MAINHAND`, слоты 2–27 = персистентный рюкзак `InventoryComponent`), пакет `OpenInventoryC2SPayload` (`soulmate:open_inventory`), отдельная кнопка **`Inventory`** в `CompanionMenuScreen` и команда `/companion inventory`.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (23 JUnit 5 теста; в реальном клиенте проверен автоподбор 3 брошенных факелов в состоянии idle и визуально проверен скриншот `0003_stage4_companion_inventory.png` — все предметы Друга видны в 27-слотовом инвентаре).

### Хотфикс #7: Рендер инструментов/оружия в руках (`ItemInHandLayer`) + рубка ствола строго снизу вверх
- **Причины (по отчёту пользователя):**
  1. `CompanionEntityRenderer` наследовал `LivingEntityRenderer` напрямую и не добавлял `ItemInHandLayer` и позу `ArmPose.ITEM`, поэтому предметы в руках не рисовались в 3D.
  2. На склонах сканер мог сначала срубить среднее бревно (`dy = 0`), оторвав нижний пенёк (`dy = -1`) от листвы, из-за чего `isNaturalTreeLog` пропускал оставшийся нижний блок.
- **Фикс:**
  - `CompanionEntityRenderer`: добавлен `new ItemInHandLayer<>(this)` и установка `rightArmPose`/`leftArmPose = ArmPose.ITEM` при наличии предмета в руке.
  - `BudgetedBlockScanner.resolveLowestExposedTrunkLog`: при обнаружении любого бревна естественного дерева сканер всегда спускается до самого нижнего открытого бревна ствола, чтобы дерево рубилось строго снизу вверх без пропусков.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (23 JUnit 5 теста, визуально проверен скриншот `0004_stage4_companion_holding_tool.png` с железной киркой в руке и `0003_stage4_companion_inventory.png`).

### Хотфикс #8: Избирательная сдача только вновь добытых ресурсов (без сброса всего инвентаря Друга)
- **Причина (по отчёту пользователя):** `DepositOrOfferItemsNode` вызывал `transferCollectedToOwner`, который сбрасывал все не-инструментальные предметы из сумки Друга после завершения `ChopWoodTask` / `FindFoodTask` / `MineBlocksTask` (включая `AskToGatherRequest`).
- **Фикс:** добавлены `CompanionView.snapshotInventoryCounts()` и `offerGainedItemsToOwner(beforeCounts, optionalItemSpec)` (реализовано через `InventoryComponent.transferGainedToOwner`). Все 3 задачи снимают снимок сумки при старте и отдают владельцу **только новодобытые предметы** (`#minecraft:logs` для `ChopWoodTask`, `food` для `FindFoodTask`, любые новые дропы для `MineBlocksTask`), оставляя всё прежнее содержимое рюкзака нетронутым.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (23 JUnit 5 теста; в реальном клиенте подтверждено `beef=2, keptBagBread=2` — ранее лежавший в сумке хлеб остался у Друга).

---

## 2026-12-06 — Ядровый 3D-алгоритм A* и анализатор местности (Core Navigation Engine)

### Что реализовано и проверено
- **Чистый Pure-Java модуль `com.soulmate.api.pathing` + `com.soulmate.ai.pathing`:**
  - `CellType` (9 классов местности: `AIR`, `SOLID`, `WATER`, `HAZARD`, `FENCE`, `WOODEN_DOOR`, `FENCE_GATE`, `IRON_DOOR`, `CLIMBABLE`), `MoveStep` (13 явных действий: `WALK`, `DIAGONAL`, `STEP_UP`, `DROP_DOWN`, `JUMP_GAP`, `SWIM`, `CLIMB`, `OPEN_DOOR`, `OPEN_GATE`, `ACTIVATE_DOOR`, `PLACE_BRIDGE`, `PILLAR_UP`, `BREAK_WALK`), `PathCapabilities`, `PathResult`, `PathStepStatus`, `TerrainView`.
  - `PathCosts` (явная таблица весов + штраф близости к лаве/опасностям) и `TerrainAnalyzer` (проверка 2-блочного роста, запрет диагонального срезания углов, безопасные спуски ≤ 3 блока, запрет прыжка над лавой, учёт точного запаса блоков для `PLACE_BRIDGE`/`PILLAR_UP`, защита сундуков/бедрока/кроватей при `BREAK_WALK`).
  - `AStarPathfinder` + возобновляемый `BudgetedJob` (`long`-упаковка координат, допустимая 3D Octile-эвристика, цели по точке и по досягаемости от глаз `eyeY` + `lineOfSight`).
- **Адаптер мира и 20 Hz исполнитель (`com.soulmate.core.pathing`):**
  - `MinecraftTerrainView` (локальный кэш `CellType`, `MutableBlockPos`, поиск ближайшей кнопки/рычага `findDoorActivator` рядом с железной дверью).
  - `AStarPathExecutor` (плавное движение, прыжки через 1-блочные ямы, плавание, лестницы, открывание деревянных дверей, калиток и железных дверей через кнопки/рычаги с **гарантированным закрытием за собой** после выхода из проёма, установка строительных блоков из сумки для мостов/столбов, честное проламывание преград с трещинами и выбором инструмента).
  - `CompanionNavigationService` — встроен в `CompanionEntity` как **основной движок навигации** для `MoveToPosNode`, `FollowOwnerNode`, `ReturnToOwnerNode` и `CompanionWorldOps.isPathReachable` (64 узла/серверный тик без фризов TPS); добавлена команда `/companion pathdebug` (частицы маршрута) и метрики `AStar:` в `/companion debug`.
- **Проверки:**
  - JUnit 5: **45 тестов** (включая **22 новых теста** в `AStarPathfinderTest` на ASCII 3D-картах — стены, U-ловушки, диагональные углы, холмы, обрывы, ямы, низкие потолки, реки/мосты, лава, заборы, калитки, деревянные и железные двери с кнопкой/рычагом, мосты над лавой, столбы вверх, проламывание тупика, закрытая пещера, многотиковый бюджет).
  - Реальный клиент `.\gradlew.bat build runClientGameTest --no-daemon`: **`BUILD SUCCESSFUL`**, 0 ошибок мода:
    - Полоса препятствий #1 (`FenceGate`): Друг открыл калитку, зашёл в загон за арбузом, вернулся к игроку и **закрыл калитку за собой** (`melons=2, gateClosed=true`).
    - Полоса препятствий #2 (`IronDoor + Lever`): Друг переключил рычаг рядом с железной дверью в бедроковой комнате, прошёл внутрь, добыл `emerald_block` и принёс игроку (`ownerEmeraldBlocks=1`).
    - Проверена команда `/companion pathdebug` + вся регрессия Этапов 1–4.

### Хотфикс #9: Устранение 5-секундных пауз A* в листве + непрерывная добыча смежных блоков/стволов
- **Причины (по видео и отчёту пользователя):**
  1. `MinecraftTerrainView.hasLineOfSight` и `CompanionWorldOps.hasLineOfSightToBlock` считали прохождение луча через листву по-разному: A* возвращал `ARRIVED` у куста, а `MoveToPosNode` считал цель невидимой и ждал таймаута `3–7` секунд.
  2. Мягкая листва (`#minecraft:leaves`) имела высокую стоимость расчистки (`9.9`), стартовый пакет A* (`64` узла) тратил ~19 тиков на недосягаемые деревья за обрывом, а повторное сканирование того же недосягаемого дерева сжигало по 4 тика на каждое бревно.
  3. После слома блока `MineBlocksTask` и `ChopWoodTask` сбрасывали сканер на центр вокруг Друга и могли убежать к другому блоку, игнорируя блок прямо за сломанным.
- **Фикс:**
  - Единая функция видимости `CompanionWorldOps.hasLineOfSightFromEye` (до 6 слоёв листвы) + предохранитель `arrivedMismatchTicks` в `MoveToPosNode`.
  - Дешёвая расчистка листвы (`breakCost = 0.5`, `base = 1.5` в `TerrainAnalyzer`), быстрый стартовый burst A* (`240` узлов на первом тике, `128`/тик далее), мгновенный пропуск уже известных недосягаемых целей внутри одного тика.
  - Приоритетный поиск смежных блоков (`findAdjacentTargetBlock` и `findAdjacentNaturalLog`) для непрерывной добычи жил/стен и целых стволов.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (45 JUnit 5 тестов; в реальном клиенте подтверждено `MineBlocks anti-xray & contiguous-vein verified: front+behind=mined, buriedDirtUnderGrass=intact` + все тесты A*).

### Улучшение A* #2: 2-блочный паркур-прыжок через зазоры (кроны деревьев / овраги)
- **По видео пользователя:** Друг уверенно залез по джунглям и бежал по кронам деревьев, но останавливался перед 2-блочным зазором между кронами.
- **Добавлено:** `PathCosts.JUMP_GAP_WIDE = 3.40`, поддержка 2-блочных прыжков (`±3` по X/Z с приземлением на `y` или `y - 1`, строго запрещено над `HAZARD`) в `TerrainAnalyzer`, точный запуск прыжка с переднего края блока в `AStarPathExecutor` и юнит-тест `jumpsAcrossTwoBlockTreetopGapAndForbidsThreeBlockChasmWithoutBlocks`.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (45 JUnit 5 тестов, 0 ошибок мода).

### Полировка A* #3: Естественная дистанция подхода к блокам (`≤ 2.8` по горизонтали, `4.8` по вертикали)
- **По видео пользователя:** при `reach = 4.6` Друг рубил берёзу с дистанции ~`4` блока, не всегда доставал 6-е верхнее бревно по диагонали и стоял далеко от падающего дропа.
- **Фикс:** в `AStarPathfinder.Goal.isSatisfied` и `MoveToPosNode.isWithinNaturalReach` добавлено ограничение горизонтального подхода `≤ 2.8` блока при сохранении вертикальной досягаемости от глаз `4.8` блока + увеличен радиус подбора в `ChopWoodTask` до `4.5`.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — `BUILD SUCCESSFUL` (45 JUnit 5 тестов, 0 ошибок мода).

### Хотфикс #10: Безупречный выход из ям (1-блочных, 2-блочных и с нависшим потолком) без подпрыгивания на месте
- **Причины (по видео пользователя):**
  1. `CompanionNavigationService.startJob` брал сырой `companion.getBlockY()` — при перестроении пути в полёте/прыжке внутри 2-блочной ямы (`y = floor + 1.x`) A* считал, что Друг стоит на уровне `floor + 1`, и строил невозможный `STEP_UP` на край ямы (`floor + 2`); затем на 45-м тике застревания перестроение снова срабатывало в момент прыжка → бесконечный цикл прыжков у стенки.
  2. `AStarPathExecutor` на `STEP_UP` (и на `BREAK_WALK` вверх) полагался только на `MoveControl` в воздухе (`getFlyingSpeed = 0.02`), из-за чего в узкой яме 1×1 горизонтальная скорость гасилась стенкой и Друг падал обратно; кроме того, `BREAK_WALK` вверх вообще не вызывал прыжок, а `advanceStep` срабатывал при `Math.abs(dy) <= 0.65` до фактического выхода ног на уступ.
  3. Сдвиг игрока на 2 блока во время копания ступеньки (`BREAK_WALK`) или прыжка отменял текущий шаг (`executor.clearPath()`).
- **Фикс:**
  - `CompanionNavigationService.resolveStartPos`: проекция стартовой точки в воздухе вниз до реального пола/воды/лестницы + защита активного шага (`executor.isBusyAction()`) от сброса при небольшом сдвиге владельца.
  - `AStarPathExecutor`: немедленный `NEEDS_REPLAN` при `dy > 1.25` на земле; точный `steerStepUp` с мягким горизонтальным выходом на уступ после набора высоты края (`getY() >= ty - 0.25`) для `STEP_UP`, ступенчатого `BREAK_WALK` и выхода из воды `SWIM`; честная проверка вертикального прибытия (`getY() >= ty - 0.18`) и незавершённого ломания блока.
  - `TerrainAnalyzer.tryBreakThrough`: поддержка проламывания нависшего блока прямо над головой `(x, y + 2, z)` при выходе из карманов/ям.
- **Проверка:**
  - JUnit 5: **47 тестов** (добавлены `escapesTwoBlockDeepPitByDiggingStairWhenNoBlocksInBag` и `escapesPitWithOverhangCeilingBlockAboveHead`) — **`BUILD SUCCESSFUL`**.
  - Реальный клиент `.\gradlew.bat runClientGameTest`: **`BUILD SUCCESSFUL`**, 0 ошибок мода; добавлен и пройден живой тест выхода из ям 1×1 глубиной **1 блок** и **2 блока** при **0 строительных блоков в сумке** (`[AStarGameTest] 1-block & 2-block pit escape verified: companionY=-60, surfaceY=-60`, оба сценария пройдены суммарно за ~3 секунды).

### Хотфикс #11: Исправление `PILLAR_UP` и защита всех шагов действий (`isActionPending`)
- **Причина (по видео пользователя):** в `AStarPathExecutor.tick` проверка прибытия (`horizSq <= ARRIVAL_HORIZ_SQ && verticalArrived`) срабатывала на пике прыжка (`y >= ty - 0.18`) **до** того, как `PILLAR_UP` успевал поставить блок под ноги (`y >= underPos.y + 0.90`). Шаг пропускался без установки блока, Друг падал обратно в 2-блоковую яму и зацикливался (даже когда у него в сумке была земля).
- **Фикс:**
  - В `AStarPathExecutor` добавлена универсальная проверка `isActionPending(level, step)` для всех шагов с изменением мира (`PILLAR_UP`, `PLACE_BRIDGE`, `BREAK_WALK`, `OPEN_DOOR`, `OPEN_GATE`, `ACTIVATE_DOOR`) — `advanceStep()` никогда не сработает, пока блок не поставлен / не сломан / дверь не открыта.
  - Для `PILLAR_UP`: центрирование по колонне в полёте, установка блока строго при `y >= underPos.y + 1.00` (исключает застревание ног в свежепоставленном блоке) и плавная посадка.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (47 JUnit 5 тестов, 0 ошибок мода); добавлен и пройден живой тест выхода из 2-блоковой бедроковой ямы с 4 землёй в сумке (`[AStarGameTest] PILLAR_UP bedrock pit escape verified: placedBlock=Block{minecraft:dirt}, companionY=-60, remainingDirt=3` — пройден за ~1 секунду).

### Хотфикс #12: Строительные блоки из руки (`MAINHAND`) + надёжное приземление на узкий 1-блоковый бортик
- **Причины (по видео пользователя с `+`-образной бедроковой ловушкой):**
  1. `InventoryComponent.countPlaceableBlocks()` и `consumePlaceableBlock()` проверяли только слоты рюкзака `2–27`, полностью игнорируя слот 1 (`EquipmentSlot.MAINHAND`), куда игрок положил землю; вдобавок список `isDisposableBuildingBlock` не включал `deepslate`, `blackstone`, `grass_block`, `mud`, `podzol`, `rooted_dirt`, `basalt`, `calcite`, `terracotta` и т.д.
  2. На `STEP_UP` / `PILLAR_UP` / `JUMP_GAP` переход `advanceStep()` мог сработать ещё в полёте до фактического `companion.onGround()` на узком 1-блоковом краю бедрокового креста, из-за чего Друг срывался обратно в центр шахты.
- **Фикс:**
  - `InventoryComponent`: перегрузки `countPlaceableBlocks(CompanionEntity)` и `consumePlaceableBlock(CompanionEntity)` с поддержкой `MAINHAND` (слот 1) и расширенным набором безопасных строительных блоков; подключено в `CompanionNavigationService` и `AStarPathExecutor`.
  - `AStarPathExecutor`: обязательное приземление `companion.onGround()` перед завершением `STEP_UP`, `PILLAR_UP` и `JUMP_GAP`; уточнён порог установки блока в `PILLAR_UP` (`underPos.y + 0.96` + мягкое выравнивание на `underPos.y + 1.01`) и выход на уступ в `steerStepUp` (`horizDist <= 1.20`, `0.21`).
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (47 JUnit 5 тестов, 0 ошибок мода); добавлен и пройден живой тест точь-в-точь из видео (`[AStarGameTest] '+' bedrock cross + MAINHAND PILLAR_UP -> rim STEP_UP -> DROP_DOWN verified: distSq=12.21` — ~1 секунда).

### Хотфикс #13: Плавный взгляд вперёд по маршруту и устранение разворотов головы на спусках
- **Причины (по видео пользователя):**
  1. На спусках `DROP_DOWN` Друг пролетал центр текущего 1-блокового вейпойнта в воздухе до того, как высота достигала `Math.abs(dy) <= 0.65`, и `MoveControl` на пару тиков разворачивал его на 180° назад к уже пройденной клетке.
  2. Во время движения по A* `LookControl` не получал цели — голова пассивно догоняла крутящийся корпус на `10°/тик` и сохраняла старый наклон `xRot`, а при остановке `FollowOwnerNode` оставалась повёрнутой вбок до следующего тика `IdleLookAroundNode`.
- **Фикс:**
  - `AStarPathExecutor`: добавлен 20 Hz взгляд вперёд по маршруту `updateTravelLook()` (на 2 шага вперёд на уровне глаз с ограничением `18°`/`30°`, без взгляда себе под ноги), плавный пропуск перелёта `passedIntoNext` для `WALK`/`DIAGONAL`/`DROP_DOWN` и прямой вызов `getLookControl().setLookAt(...)` при ломании блока в `handleBreakStep`.
  - `FollowOwnerNode`: мгновенный перевод взгляда на владельца (`view.lookAt(...)`) сразу в момент остановки следования.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (47 JUnit 5 тестов, полный прогон реального клиента, 0 ошибок мода).

### Хотфикс #14: Настоящий фикс кручения головы и корпуса (`MoveControl` + `LookControl` в Minecraft 26.3)
- **Причины (подтверждены по байткоду MC 26.3):**
  1. `LookControl.clampHeadRotationToBody()` в ванили срабатывает только при `!mob.getNavigation().isDone()`, но под нашим A* ванильная навигация остановлена (`isDone() == true`) — поэтому голова не зажималась относительно корпуса, а `updateTravelLook()` конфликтовал с `MoveControl`, ещё сильнее закручивая голову и корпус.
  2. Ванильный `MoveControl.rotlerp(...)` поворачивает корпус до `90°` за тик, а `BodyRotationControl` мгновенно копирует `yBodyRot = yRot`, создавая резкие рывки на 1-блоковых поворотах сетки.
- **Фикс:**
  - `CompanionEntity`: переопределены `moveControl` (лимит поворота `22°/тик`), `lookControl` (при активном A* голова синхронизируется с `yBodyRot` на `22°/тик` и строго зажимается в пределах `getMaxHeadYRot() = 55°`).
  - `AStarPathExecutor`: убран конфликтующий `updateTravelLook()`, добавлено мягкое сглаживание руления между соседними плоскими шагами `WALK`/`DIAGONAL`.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (47 JUnit 5 тестов, полный прогон реального клиента, 0 ошибок мода).

### Хотфикс #15: Устранение разворотов на 180° при перестроении A*, падениях `DROP_DOWN` и остановке
- **Причины (по видео пользователя):**
  1. При многотиковом перестроении пути A* Друг успевал пробежать `0.6–1.2` блока вперёд, а `setPath()` всегда начинал с `stepIndex = 0` — клетка оказывалась позади него, вызывая разворот на 180° назад.
  2. Лимит `22°/тик` в `MoveControl` на полном бегу создавал широкий радиус разворота, из-за чего Друг пролетал мимо 1-блокового вейпойнта и делал круг на 180° обратно.
  3. В полёте над точкой приземления `DROP_DOWN` (особенно на последнем шаге) `MoveControl` продолжал тянуть назад к центру клетки.
- **Фикс:**
  - `AStarPathExecutor.setPath`: пропуск до 3 стартовых `WALK`/`DIAGONAL`/`DROP_DOWN` клеток, которые Друг уже прошёл во время вычисления нового пути; в `DROP_DOWN` во время падения над точкой приземления руление идёт к следующему шагу, а не назад.
  - `CompanionNavigationService`: не сбрасывает текущий путь (`executor.clearPath()`) при старте нового поиска A*, чтобы Друг не тормозил на месте в середине шага.
  - `CompanionEntity`: скорость поворота `45°/тик` (нет ни ванильных 90°-рывков, ни орбит вокруг вейпойнта), `getMaxHeadYRot() = 65°`, плавный поворот плеч `yBodyRot` к цели взгляда в покое.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (47 JUnit 5 тестов, полный прогон реального клиента, 0 ошибок мода).

### Полировка A* #4: Привязка взгляда Друга к игроку / конечной точке маршрута
- **По предложению пользователя:** в `CompanionNavigationService.tickSteering` добавлена 20 Hz привязка взгляда `updateDestinationGaze(level)` — при следовании взгляд держится на глазах владельца (`owner.getEyeY()`), при выполнении приказа — на конечной точке/блоке `activeGoal` (уступая приоритет ломаемому блоку, пока `executor.isActivelyBreaking()`), при этом `CompanionEntity.lookControl` ограничивает поворот шеи естественными `±65°` от корпуса.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (47 JUnit 5 тестов, полный прогон реального клиента, 0 ошибок мода).

---

## 2026-12-06 — Ядро «Мини-мозга» (Фаза A): Тактические советники + вертикальное строительство и безопасный спуск без урона от падения

### Что реализовано (100% оригинальный код на базе ядра SoulMate)
1. **Расширение ядра 3D A* (`MoveStep.Kind.DESCEND_BREAK` + `PILLAR_UP` сквозь листву):**
   - `MoveStep`, `PathCosts`, `TerrainAnalyzer`:
     - `PILLAR_UP` научился проламывать мягкую листву/блоки прямо над головой (`(x, y+2, z)` с `breakCost <= 3.0`, сохраняя цель в `secondaryPos`), чтобы Друг мог строиться вверх сквозь густую крону деревьев.
     - Добавлен безопасный вертикальный спуск `DESCEND_BREAK` — Друг ломает блок прямо под ногами, только если ниже нет `HAZARD`/`FENCE` и безопасная площадка/вода находится в пределах `<= maxDropHeight` (0 урона от падения). На естественных скалах ломается минимум блоков до высоты безопасного прыжка (`<= 3`), а собственные временные подпорки (`SCAFFOLD_BREAK_COST = 0.35`, `base = 0.45`) разбираются сверху вниз полностью, чтобы не оставлять земляные столбы в мире и возвращать блоки в рюкзак.
2. **Учёт собственных подпорок и исполнение (`ScaffoldTracker` + `AStarPathExecutor` + `CompanionNavigationService`):**
   - `ScaffoldTracker`: кольцевой буфер до 24 блоков с TTL 2400 тиков, фиксирующий блоки, поставленные самим Другом (`PILLAR_UP` / `PLACE_BRIDGE`).
   - `MinecraftTerrainView`: выдаёт скидку `SCAFFOLD_BREAK_COST = 0.35` для собственных подпорок.
   - `AStarPathExecutor`: в `PILLAR_UP` сначала сбивает `secondaryPos` (листву над головой), затем прыгает и ставит блок под ноги; в `DESCEND_BREAK` проверяет, что на блоке не стоит игрок (`isAnyPlayerStandingOn`), центрируется, ломает блок под ногами (со смещённым вперёд взглядом против `atan2(0,0)`-спина головы) и дожидается приземления `onGround()`.
   - `CompanionNavigationService`: исправлено немедленное возвращение `PathStepStatus.UNREACHABLE`, если многотиковый поиск A* завершился неудачей во время `tickSteering()`; в `/companion debug` добавлены поля `scaffolds=<n> | tactical=<note>`.
3. **Реестр тактических советников (`TacticalAdvisorRegistry`) и `GatherScaffoldBlocksAdvisor`:**
   - Публичный API в `com.soulmate.api.tactical.*` (`TacticalAdvisor`, `TacticalContext`, `TacticalPlan`) + `SoulMateRegistries.tacticalAdvisors()` + dogfooding-регистрация в `SoulMateCoreAddon`.
   - `GatherScaffoldBlocksAdvisor` (приоритет `100`): когда цель находится на высоте `dy >= 4`, а в сумке не хватает строительных блоков, ищет безопасный природный блок земли/дёрна в радиусе 6 блоков (под открытым небом, без соседней жидкости, не под ногами игрока и не под ногами Друга) и формирует план `GATHER_SCAFFOLD(pos, 1..4)`.
4. **Интеграция в BT-узлы (`MoveToPosNode`, `ChopWoodTask`, `FollowOwnerNode`, `ReturnToOwnerNode`):**
   - `MoveToPosNode`: при `UNREACHABLE` запрашивает `consultTacticalAdvisors(target)`, при получении `GATHER_SCAFFOLD` сам подходит, выкапывает 1–4 безопасных блока земли, подбирает дроп и продолжает путь к исходной высокой цели через `PILLAR_UP`.
   - `ChopWoodTask`: добавлена очередь связанного ствола `activeTreeQueue` (`collectConnectedTreeLogs`, ограниченный BFS до 48 брёвен одного вида снизу вверх), чтобы высокие берёзы/дубы срубались полностью без висячих верхушек.
   - `ReturnToOwnerNode` и `FollowOwnerNode`: при нахождении на собственной подпорке (`isStandingOnOwnScaffold()`) Друг сначала разбирает столб и спускается на землю перед сдачей ресурсов или остановкой.

### Проверки
- **JUnit 5 (`.\gradlew.bat test --no-daemon`):** **53 теста** (добавлены 4 теста в `AStarPathfinderTest` и 2 теста в `TacticalPlannerTest`) — **`BUILD SUCCESSFUL`**.
- **Реальный клиент Minecraft 26.3 (`.\gradlew.bat build runClientGameTest --no-daemon`):** **`BUILD SUCCESSFUL`**, 0 ошибок мода.
  - `[TacticalGameTest] Tall 7-block birch tree + canopy pillar + safe descent verified: topAir=true, hp=20.0/20.0, ownerBirch=7, nav=FOUND | steps=2 (rem=0) | expanded=3 | 0.10ms | scaffolds=0 | tactical=gather_scaffold(3 earth)` (пройдено за ~7 секунд при 0 строительных блоков на старте!).
  - `[TacticalGameTest] 6-block pillar DESCEND_BREAK verified: hp=20.0/20.0, companionY=-60, surfY=-60` (спуск с 6-блокового столба с 0 урона от падения за ~4 секунды!).

### Хотфикс #16: Устранение отката («телепорта назад») при взбирании на 1-блоковые уступы (`STEP_UP`) + подбор высоких брёвен
- **Причины (по видео пользователя и анализу байткода `MoveControl` MC 26.3):**
  1. В `AStarPathExecutor.steerStepUp` прыжок вызывался слишком рано (`horizDist <= 1.20` против ванильного `< 1.0`), а `nudgeHorizontallyToward(0.21)` принудительно выставлял `setDeltaMovement(0.21)` при `y >= ty - 0.30` — ещё **до** того, как ноги поднялись выше верхней грани блока (`ty`). Сущность врезалась в боковую грань блока, сервер обнулял скорость, а клиент за `updateInterval(2)` успевал интерполировать рывок вперёд и затем откатывал Друга назад.
  2. `AStarPathExecutor.setPath()` не пропускал уже пройденные стартовые шаги `STEP_UP` после перестроения пути в движении, а `CompanionNavigationService.stepNavigateToOwner()` мог перезапустить поиск пути во время прыжка при беге игрока (`thresholdSq = 36`).
  3. Дополнительно поймана мелочь при рубке 7-блоковой берёзы: `CompanionWorldOps.pickupNearbyItems` использовал жёсткий вертикальный радиус `3.0`, из-за чего верхнее бревно, отскочившее на листву, могло не подбираться сразу (`PickupNearbyItemsNode` в `ChopWoodTask` расширен до `6.0`, вертикальный `yInflate = Math.max(3.0, radius)`).
- **Фикс:**
  - `AStarPathExecutor.steerStepUp`: порог прыжка `horizDist <= 0.98` (как в ванильном `MoveControl`), мягкий доводчик `nudgeHorizontallyIfStalled(0.09, 0.14)` срабатывает только после реального выхода ног выше уступа (`y >= ty - 0.02`) и только при застревании у стенки ямы (`forwardSpeed < 0.09`). На обычных склонах/ступеньках работает чистая ванильная физика без скачков `setDeltaMovement`.
  - `AStarPathExecutor.setPath`: пропуск уже преодолённых стартовых `STEP_UP`; `CompanionNavigationService`: защита активного прыжка/действия от перестроения (`thresholdSq = 144`).
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (53 JUnit 5 теста + полный прогон реального клиента MC 26.3 включая ямы 1×1, `+`-крест из бедрока, 7-блоковую берёзу и 6-блоковый столб, 0 ошибок мода).

### Полировка реализма: физическое выбрасывание предметов игроку и честный физический сбор дропа
- **Запрос пользователя:** убрать мгновенную телепортацию предметов в инвентарь игрока и мгновенный дальний «пылесос» при добыче — Друг должен сам подходить к выпавшему дропу и собирать его, а затем подходить к игроку и выбрасывать предметы ему.
- **Что сделано:**
  - **Физический бросок игроку (`CompanionWorldOps.tossStackTowardOwner` + `InventoryComponent` + `DepositOrOfferItemsNode` + `GiveRequestedItemNode`):** все передачи (`transferCollectedToOwner`, `transferMatchingToOwner`, `transferGainedToOwner`) теперь подходят к владельцу (`stopDistance = 2.4`), смотрят на него, взмахивают рукой и физически бросают `ItemEntity` по параболической дуге прямо к груди игрока (`pickUpDelay = 6` тиков, защита от обратного подбора самим Другом `SELF_THROWN_IGNORE_TICKS = 200` тиков). После броска Друг ~0.8 с (`16` тиков) провожает взглядом летящие предметы, прежде чем отчитаться о выполнении.
  - **Честный физический сбор дропа (`CollectDropsNode` + `CompanionWorldOps.findNearestCollectibleDrop`):** вертикальный радиус `pickupNearbyItems` зажат до естественного `<= 2.0`, пассивный контактный подбор работает каждые 4 тика в радиусе `1.5`. Новый лист BT `CollectDropsNode` физически подходит по 3D A* (`reach = 1.30`) к каждому выпавшему предмету (проектируя падающие сверху брёвна на пол под ними и при необходимости разбирая собственную подпорку через `DESCEND_BREAK`) и подбирает дроп только в радиусе касания `1.65`.
  - Подключено во все задачи и сбор земли под подпорку: `ChopWoodTask`, `MineBlocksTask`, `FindFoodTask`, `AskForItemRequest`, `MoveToPosNode`.
- **Проверка:** `.\gradlew.bat runClientGameTest` + `.\gradlew.bat build --no-daemon` — **`BUILD SUCCESSFUL`**, все **53 JUnit 5 теста** и все живые сценарии реального клиента MC 26.3 (рубка обычной и 7-блоковой берёзы, добыча камня/земли/изумруда, поиск еды, просьбы `AskForItem`/`AskToGather`) пройдены с реальным сбором дропа ногами и физическим броском игроку (`tossed 5 / 3 / 2 / 7 item(s)`).

---

## 2026-12-06 — Полный рефакторинг ядра в единый 4-слойный «Мозг» (`CompanionBrain`, фазы R1–R5)

### Выполненные фазы и коммиты
- **R1 (`b156fc5`):** Создан единый оркестратор `CompanionBrain` (`core/brain/CompanionBrain.java`) и приоритетный контроллер взгляда `GazeController` (`BLOCK_BREAK > INTERACT_AND_TOSS > COMBAT > NAVIGATION_DEST > IDLE`). `CompanionEntity` сведён к одному вызову `brain.tick(level)`; `/companion debug` и `describeStateForDialogue()` читают единый срез состояния мозга.
- **R2 (`459632d`):** `CompanionWorldOps` (645 → 92 LOC) разбит на `WorldPerceptionService` и `WorldInteractionService`; политика предметов вынесена из `InventoryComponent` (416 → 309 LOC) в `ItemPolicy`.
- **R3 (`5f3fdc0`):** Модульный 3D A*:
  - `TerrainAnalyzer` (537 → 92 LOC) переведён на `MovementRuleRegistry` (zero-allocation кэш-массив) и 5 независимых чистых правил (`WalkAndDiagonalRule`, `VerticalParkourRule`, `FluidAndClimbRule`, `DoorAndGateRule`, `TerrainModifyRule`), зарегистрированных через `SoulMateCoreAddon`.
  - `AStarPathExecutor` (720 → 224 LOC) разделён на лёгкий координатор и 3 обработчика (`TravelStepHandler`, `DoorGateStepHandler`, `TerrainActionStepHandler`); частицы отладки вынесены в `PathDebugRenderer`.
- **R4 (`1fefcac`):** Единый контур тактик и рефлексов:
  - `TacticalPlan` теперь несёт исполняемую фабрику `Supplier<BtNode>`; `GatherScaffoldActionNode` вынесен из `MoveToPosNode` (332 → 235 LOC — снова чистый атомарный лист без хардкода земли).
  - Введены `CompanionReflex`, `ReflexRegistry`, `ReflexBranchNode` (приоритет `80`), `ReflexPerceptionService` и 3 встроенных рефлекса Фазы B: `ExtinguishFireReflex` (бежит в воду при горении), `YieldToBuilderReflex` (вежливо отходит из блока прицела строящегося игрока), `EscapeEnclosureReflex` (выбирается из замкнутых ям/коробок).
- **R5:** Добавлен шов для Этапа 5 `SkillModifierQuery` (привязан в `CompanionBrain.skillModifiers()` и `destroyProgressPerTick`), актуализированы `ARCHITECTURE.md`, `EXTENDING.md` (рецепты добавления рефлекса, тактики и правила A* одним классом) и `MODLOG.md`.

### Итоговые проверки
- **JUnit 5:** **55 тестов** (включая `MovementRuleRegistry`, исполняемый `TacticalPlan`, вытеснение рефлексов в `ReflexBranchNode`) — **`BUILD SUCCESSFUL`**.
- **Реальный клиент Minecraft 26.3 (`runClientGameTest`):** **`BUILD SUCCESSFUL`**, 0 ошибок мода — пройдены все сценарии Этапов 1–4, 3D A*, высокой 7-блоковой берёзы, 6-блокового столба, физического сбора/броска лута, плюс 2 новых живых теста рефлексов:
  - `[ReflexGameTest] ExtinguishFireReflex verified: onFire=false, inWater=true, tactical=reflex:extinguish_fire`
  - `[ReflexGameTest] YieldToBuilderReflex verified: blockingAim=false`

### Полировка динамики: плавные «человеческие» движения, разгон/торможение и спокойный взгляд
- **Запрос пользователя:** сделать движения и реакции Друга менее резкими (чтобы при развороте игрока Друг не прилетал ускоренно на месте).
- **Что сделано:**
  - `CompanionEntity`: базовая скорость снижена до естественной `0.28`, лимит поворота корпуса `32°/тик`, возврат головы `18°/тик`.
  - `TravelStepHandler` + `AStarPathExecutor` + `CompanionNavigationService`: плавный разгон и торможение (`+0.055 / -0.085` за тик), плавное замедление на последних 2.4 блоках перед остановкой, притормаживание в резких поворотах (`> 50°`), динамическое обновление `setMoveSpeed()` при сближении с игроком и корректный флаг `setSprinting()` только при реальном догоне.
  - `FollowOwnerNode`: 3-ступенчатый темп по дистанции (`0.84` спокойный шаг ≤ 7 бл., `0.98` лёгкий бег 7–11.5 бл., `1.12` спринт > 11.5 бл.) + естественная 5-тиковая пауза реакции с переводом взгляда на владельца перед стартом с места.
  - `GazeController`: мягкие скорости поворота взгляда (`9–24°/тик`) и плеч в покое (`7.5°/тик`).
- **Проверка:** `.\gradlew.bat runClientGameTest` + `.\gradlew.bat build --no-daemon` — **`BUILD SUCCESSFUL`** (55 JUnit 5 тестов + полный живой прогон MC 26.3, 0 ошибок мода).

### Очистка мёртвого кода (Dead Code Audit)
- **Удалены 5 мёртвых классов:** `PickupNearbyItemsNode` (вытеснен `CollectDropsNode`), неиспользуемые BT-декораторы `ConditionGuardNode`, `InverterNode`, `RepeatUntilNode`, а также избыточный фасад-обёртка `CompanionWorldOps` (все оставшиеся внутренние вызовы в `CompanionBrain`, `CompanionEntityView`, `MinecraftTerrainView`, `BudgetedBlockScanner` переведены напрямую на `WorldPerceptionService` и `WorldInteractionService`).
- **Удалены неиспользуемые методы и устаревшие перегрузки:** `WorldPerceptionService.resolveWalkableTarget` / `isStandable` (наследие до A*), `CompanionView.navigateTo` / `CompanionEntityView.navigateTo`, устаревшие обёртки в `InventoryComponent` (`countPlaceableBlocks`, `consumePlaceableBlock`, `isEdible`, `isDisposableBuildingBlock`, `matchesItemSpec`), `CellType.isDoorOrGate`, `TaskQueueComponent.cancelActive`, `CompanionNavigationService.isPathDebugEnabled`, `CompanionMenuScreen.activeTab`.
- **Удалены 12 неиспользуемых импортов** (в `src/main`, `src/client`, `src/gametest`) и обновлены примеры в `ARCHITECTURE.md` и `EXTENDING.md`.
- **Осознанно сохранены публичные швы расширения:** `SoulMateEvents`, `SkillModifierQuery` + `CompanionBrain.setSkillModifiers()`, `CompanionBrain.describeStateForDialogue()`, `TacticalPlan.custom(...)`, базовые покрытые тестами узлы BT (`SelectorNode`, `ParallelNode`, `CooldownNode`, `TimeoutNode`).
- **Проверка:** `.\gradlew.bat build compileGametestJava --no-daemon` — **`BUILD SUCCESSFUL`** (55 JUnit 5 тестов, чистая компиляция всех 4 source sets, `-341` чистых строк кода).

### Мягкая совместимость с Wildfire's Female Gender Mod (`female_gender_mod` 5.0.0+ на MC 26.3)
- **Анализ репозитория `FemaleGenderMod/FemaleGenderMod` (`multiloader`, `stonecutter active "26.3"`):**
  - В 5.0.0 на Minecraft 26.x mod ID сменился с `wildfire_gender` на **`female_gender_mod`** (`WildfireAPI.MODID`), а `fabric.mod.json` помечает `wildfire_gender` как `breaks`.
  - `WildfireClientAPI.getConfig(LivingEntity)` и `WildfireGenderClientFabric.registerRenderLayers` обслуживают только `Player`/`Mannequin`/`ArmorStand`, но нативные `GenderLayer<STATE extends HumanoidRenderState, MODEL extends HumanoidModel<STATE>>` и `GenderArmorLayer` полностью совместимы с `CompanionEntityRenderer` (`CompanionRenderState extends HumanoidRenderState`, `CompanionModel extends HumanoidModel`) при условии подачи `GenderRenderState` в Fabric `RenderStateDataKey` (`FabricClientHelper.STATE`) и тикания `BothBreastsPhysics.tick(entity)` каждый клиентский тик.
- **Что реализовано (0 жёстких зависимостей, `suggests: female_gender_mod >= 5.0.0`):**
  - `WildfireGenderCompat`: обновлён `MOD_ID = "female_gender_mod"`, добавлен флаг `bridgeActive` — `BuiltinFemaleChestLayer` уступает только если внешний мост реально привязался (безопасный автофоллбек при несовместимости версий).
  - `WildfireGenderBridge` (`src/client/.../compat/gender/`): однократное связывание через `MethodHandle` без compile-зависимости; кэш `MannequinConfigHolder` на UUID компаньона (даёт `AvatarConfig`, т.е. `hasJacketLayer = true` и `showBreastsInArmor = true`), 2-тиковый прогрев при первом появлении, тикание `BothBreastsPhysics` в `ClientTickEvents.END_CLIENT_TICK`, очистка в `ENTITY_UNLOAD` / `DISCONNECT`, инстанцирование нативных `GenderLayer` и `GenderArmorLayer`.
  - `FemaleGenderCompatLayer`: делегирует рендер непосредственно нативным `GenderLayer` и `GenderArmorLayer` (скин + куртка + физика ходьбы/прыжков/взмахов рукой + дыхание + броня + уважение клиентского переключателя `disableRendering`).
  - `FemaleGenderCompatConfig` (`config/soulmate/female_gender_compat.json`) + `FemaleGenderCompatScreen` (открывается кнопкой `Gender Mod` / `Мод тела` в `OnboardingScreen` только при активном мосте, с живым предпросмотром в мире).
- **Проверки:**
  - JUnit 5: **58 тестов** (+3 в `WildfireGenderCompatTest`) — **`BUILD SUCCESSFUL`**.
  - Живой клиент MC 26.3 (`runClientGameTest`) **без** `female_gender_mod`: **`BUILD SUCCESSFUL`** (`femaleGenderMod=false, bridgeActive=false`, встроенный слой работает штатно).
  - Живой клиент MC 26.3 (`runClientGameTest`) **с реальным `Female-Gender-Mod-5.0.0+mc26.3-fabric.jar`** из Modrinth: **`BUILD SUCCESSFUL`**, в логе подтверждено `Bound soft compatibility bridge to Female Gender Mod (female_gender_mod)` и `bridgeActive=true`, 0 ошибок/предупреждений мода и FGM, проверены скриншоты (`0000_stage2_onboarding_screen.png` с кнопкой `Gender Mod` и тостом Female Gender Mod, `0004_stage4_companion_holding_tool.png`).

### Хотфикс #17: Устранение скрытого +69% скачка скорости от ванильного `setSprinting(true)` на мобах
- **Причина (по видео пользователя + разбору байткода `Mob.setSpeed` и `LivingEntity.setSprinting`):**
  1. У `Mob` метод `setSpeed(s)` задаёт одновременно `speed = s` и `zza = s`, поэтому ускорение квадратично (`s²`).
  2. Вызов `companion.setSprinting(true)` при `effectiveSpeed >= 1.06` вешал ванильный модификатор `SPEED_MODIFIER_SPRINTING` (`+30% ADD_MULTIPLIED_TOTAL` на `MOVEMENT_SPEED`), что в квадрате давало мгновенный скачок скорости на **`1.30² = 1.69×` (+69% — до `7.32 бл/с`, быстрее спринта игрока `5.61 бл/с`)**, а при подъёме на блок (`STEP_UP`) `LivingEntity.jumpFromGround()` дополнительно добавлял горизонтальный импульс `+0.2` вперёд.
- **Фикс:**
  - `TravelStepHandler`: убран `companion.setSprinting(true)` (всегда `false`), добавлен жёсткий потолок `MAX_SPEED_MODIFIER = 1.22` (`~5.14 бл/с` — всегда ниже спринта игрока `5.61 бл/с`) и `STEP_UP_MAX_SPEED = 1.04`, плавный разгон (`0.042/тик`), торможение на последних `2.8` блоках и смягчённый импульс `JUMP_GAP`.
  - `FollowOwnerNode`: плавная непрерывная кривая скорости от дистанции (`0.90 ≈ 2.8 бл/с` вблизи → `1.20 ≈ 5.0 бл/с` на `15+` блоках) без ступенчатых скачков.
  - `CoverOwnerNode`: снижен модификатор `1.30 -> 1.18`.

### Современное горизонтальное плавание (как у игрока 1.13–26.3) и цикл кислорода
- **Что реализовано:**
  - `CompanionSwimController` (`core/pathing/`): измеряет глубину и дно под Другом без аллокаций; на мелководье (1 блок) идёт вброд без поплавка; в глубокой воде (≥ 2 блока) ныряет на ~1 блок ниже поверхности (ориентируясь над блоками дна), включает `Pose.SWIMMING` + `setSwimming(true)` и плавно скользит под водой в 3D (`~4.4 бл/с`) с естественным наклоном корпуса по траектории; при падении кислорода до `≤ 90` (3 пузырька) выходит из позы нырка, всплывает на поверхность и пережидает до `≥ 285` (95%), после чего снова ныряет и продолжает плыть; на берегу плавно вылезает на сушу и возвращается в `Pose.STANDING` (с проверкой потолка `noCollision`); в простое на воде спокойно держится у поверхности.
  - `CompanionEntity`: переопределены `getDefaultDimensions(Pose)` (`0.6×0.6`, `eyeHeight = 0.4f` в `Pose.SWIMMING` как у `Avatar`), `isVisuallySwimming()` и `updateSwimming()` (не даёт клиентскому/серверному `Entity.baseTick()` сбрасывать плавание без ванильного спринта).
  - `CompanionEntityRenderer`: извлекает `swimAmount` / `isVisuallySwimming` / `isInWater` и в `setupRotations(...)` применяет точную горизонтальную ротацию `AvatarRenderer` (`-90° - xRot` с интерполяцией `swimAmount` + `translate(0, -1, 0.3)`), а `HumanoidModel` автоматически проигрывает гребки руками и ногами; все визуальные слои (включая `FemaleGenderCompatLayer` и `BuiltinFemaleChestLayer`) поворачиваются вместе с телом.
  - `FluidAndClimbRule` + `PathCosts`: добавлены диагональные и 3D-вертикальные переходы `SWIM` (вверх из глубины и вниз при `goalY < y`), `PathCosts.SWIM = 1.95` (мосты всё ещё предпочтительнее, но реки переплываются в 5× меньше узлов A*).
  - `FollowOwnerNode` + `CompanionEntityView`: Друг не останавливается в воде, если владелец стоит на суше (`threshold = 1.5`), а аварийный порог `SurvivalNode` по кислороду сдвинут до критических `< 30` тиков, чтобы плановое всплытие не сбивало приказы.
- **Проверки:**
  - JUnit 5: **60 тестов** (+2 в `AStarPathfinderTest`: 3D-подъём со дна на берег + гистерезис кислорода `nextResurfacingState`) — **`BUILD SUCCESSFUL`**.
  - Реальный клиент Minecraft 26.3 (`.\gradlew.bat build runClientGameTest --no-daemon`): **`BUILD SUCCESSFUL`**, 0 ошибок мода — подтверждено `[SwimGameTest] Modern horizontal swimming + oxygen resurface + shore exit verified: x=97, y=-60, hp=20.0/20.0, air=300` (нырок в `Pose.SWIMMING`, всплытие при низком кислороде, пополнение воздуха, повторный нырок и выход на берег с 20/20 HP).

### Хотфикс #18 + Ускорение 3D A*: чистый выход на берег + FastUtil / Chunk Cache / Weighted A*
- **Баг выхода на берег (по видео пользователя):** поверхность воды в Minecraft находится на `y + 0.888`, а верх берегового блока — на `y + 1.0`. В момент прыжка из воды на высоте `~y + 0.90` флаг `companion.isInWater()` сбрасывался в `false` прямо в воздухе, из-за чего `executeSwimStep` выходил раньше времени и обрывал подъём, зацикливая подпрыгивание у кромки песка.
- **Фикс (`CompanionSwimController`):** увеличен импульс выхода из воды (`SHORE_EXIT_LAUNCH_VY = 0.36`) и добавлен `steerShoreExitMidAir(...)`, который подхватывает последние `0.12` блока в воздухе (`!isInWater() && !onGround()`) и мягко доводит ноги прямо на верх берега.
- **Ускорение алгоритма 3D A*:**
  - `AStarPathfinder`: примитивные коллекции FastUtil (`Long2ObjectOpenHashMap` + `LongOpenHashSet`, 0 boxing `Long`), кэш массива правил `MovementRule[]` на `BudgetedJob`, переиспользуемый `NeighborConsumer` (0 лямбда-аллокаций на узел), взвешенная 3D Octile-эвристика `f = g + 1.15 * h` (-35..60% раскрытых узлов на реках, холмах и в лесу).
  - `MinecraftTerrainView`: `Long2ByteOpenHashMap` (0 boxing) + кэш последнего `LevelChunk` (`getLoadedChunk`) для `isLoaded`, `cellAt` и `breakCostAt` (~95% обращений без хеширования `ServerChunkCache`).
  - `CompanionNavigationService`: бюджет повышен до `320` узлов на первый тик и `192`/тик далее (большинство маршрутов считаются за 1 тик `< 0.5 мс`).
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (60 JUnit 5 тестов + полный живой прогон MC 26.3, 0 ошибок мода).

### Максимальный разгон 3D A* (безопасный для TPS/ПК) + Ядерное правило взгляда «Look-Before-Act»
- **Ускорение алгоритма без ущерба для игры и ПК игрока:**
  - `AStarPathfinder`: стандартная `PriorityQueue<Node>` заменена на собственную плоскую **индексированную бинарную мин-кучу (`NodeMinHeap`)** с `O(log n)` обновлением ключа на месте (`decreaseKey` по `Node.heapIndex`, мутабельные поля узла) — 0 дубликатов узлов и лишних аллокаций при релаксации; добавлен двойной ограничитель `step(int nodeBudget, long maxNanos)` с проверкой времени каждые 32 узла.
  - `MinecraftTerrainView`: добавлен 1-слотовый кэш **`LevelChunkSection`** (`lastSectionIdx`, `lastSection`) с мгновенным обходом пустых секций через `section.hasOnlyAir()` и прямым чтением палитры `section.getBlockState(x & 15, y & 15, z & 15)`; ускорен `classify(...)` (быстрая проверка `state.isAir()`, пропуск тегов жидкостей при `fluid.isEmpty()`, быстрый выход `state.isSolidRender()` для сплошных непрозрачных кубов).
  - `CompanionNavigationService`: адаптивный бюджет `512` узлов на первый тик и `256`/тик далее при жёстком временном потолке **`1.5 мс/тик`** (`MAX_PLAN_NANOS_PER_TICK = 1_500_000L`) — на мощных ПК маршруты считаются за 1 тик (живая телеметрия `[Pit4Diag]` показала `0.09 мс` на поиск выхода из ямы), на слабых ПК планировщик гарантированно отдаёт тик без просадки TPS.
  - Однопроходные рефлексы (`CompanionReflex.tryTrigger`, `ReflexBranchNode`, `ExtinguishFireReflex`, `YieldToBuilderReflex`): устранены двойные сканы мира в `shouldTrigger` + `createNode`.
  - `EscapeEnclosureReflex`: исправлен скрытый баг с отменой `PILLAR_UP` в верхней точке прыжка — `isEnclosedInPitOrBox()` возвращает `false` в воздухе (`!onGround()`), поэтому активная навигация больше не прерывается в полёте до завершения постановки блока под ноги.
- **Ядерное правило «Смотри туда, куда действуешь» (Look-Before-Act):**
  - `GazeController`: введён наивысший приоритет `Priority.WORLD_ACTION` (плавный поворот головы `42°/тик` и плеч/корпуса `26°/тик` к цели без перехвата `yRot` у `MoveControl` после завершения действия) + метод `focusAndAim(x, y, z, holdTicks, gameTime)` с чистой геометрической проверкой `isAimedWithinTolerance` (`yaw ≤ 36°`, `bodyYaw ≤ 60°`, `pitch ≤ 40°`; для блоков прямо под ногами `horiz < 0.45` угол yaw не блокирует действие; предохранитель `MAX_AIM_WAIT_TICKS = 7` исключает софтлок).
  - `CompanionView` + `CompanionEntityView`: добавлен единый контракт ядра `focusWorldAction(x, y, z)`, которым пользуются все действия с блоками и миром:
    - `BreakBlockNode`, `GatherScaffoldActionNode`,
    - `TerrainActionStepHandler` (ломка, мосты `PLACE_BRIDGE`, подъём столбом `PILLAR_UP`, постановка из рюкзака),
    - `DoorGateStepHandler` (открытие дверей, калиток, рычагов/кнопок, а также естественный взгляд назад + взмах рукой при закрытии за собой),
    - `WorldInteractionService` (ломка, сбор/посадка урожая, охота).
  - `CompanionNavigationService.updateDestinationGaze`: не перебивает взгляд маршрутом, пока `executor.isBusyAction()`.
- **Проверка:**
  - JUnit 5: **62 теста** (+2 в `AStarPathfinderTest`: `gazeAlignmentRejectsBlocksBehindBackAndAcceptsFacingOrUnderfootBlocks` и `indexedHeapDecreaseKeyAndTimeSlicedStepRespectBudget`) — **`BUILD SUCCESSFUL`**.
  - Полный живой прогон Minecraft 26.3 (`.\gradlew.bat build runClientGameTest --no-daemon`): **`BUILD SUCCESSFUL`** (3m 14s, пройдены Stage 1–4, `FenceGate`, `IronDoor+Lever`, ямы 1–2 блока, `PILLAR_UP` из бедроковой ямы, `+`-перекрёсток, 7-блочная берёза, `DESCEND_BREAK`, рефлексы, `SwimGameTest`, перезагрузка мира, 0 ошибок мода).

### Рефакторинг архитектуры «Мозг v2» — Гибридный Когнитивный Мозг (Читабельность и Расширяемость)
- **Чистый pure-Java когнитивный слой (`com.soulmate.api.mind.*` + `com.soulmate.ai.mind.*`):**
  - `WorldSituation` + `OwnerActivity` + `SituationSensor` (10 тиков, через нативный `level.isDarkOutside()` в MC 26.3 и `WorldSituationSampler`) — единый иммутабельный снимок мира для всех будущих реакций и диалогов.
  - `EpisodicMemory` (`EpisodicMemoryView`, 16 событий, дедупликация в окне 40 тиков) — фиксирует перемены погоды/ночи, урон владельца/Друга, выполненные/проваленные задачи и защиту владельца.
  - `MindState` + `MindStateComponent` (`mood`, `trust`, `energy`) — персистентное (`Codec`) состояние, сохраняется в NBT `CompanionEntity` и `CompanionRecord` (переживает перезаход и возрождение).
  - `UtilityImpulse` + `ImpulseScore` + `UtilityImpulseRegistry` (`SoulMateRegistries.registerUtilityImpulse`) + `UtilityDirector` (гистерезис `+0.15`, `minCommitTicks`, экстренное прерывание `≥ 0.85`, пер-импульсные кулдауны, Top-3 телеметрия) + `UtilityBranchNode` (приоритет `400`, заменил жёсткие ветки `400/500`).
  - Базовые импульсы через `SoulMateCoreAddon`: `ProtectOwnerImpulse` (автономная защита строго в радиусе `≤ 8` блоков от владельца, без погонь в пещеры), `CompanionFollowImpulse`, `AmbientIdleImpulse`.
- **Декомпозиция `CompanionView` на читабельные доменные суб-фасады (`com.soulmate.api.view.*`):**
  - `body()` (`BodyControl`, включая `setCrouching`), `motor()` (`MotorControl`), `world()` (`WorldControl`), `bag()` (`BagControl`), `social()` (`SocialControl`, включая локализуемые `notifyOwnerLocalized` через `Component.translatable`), `mind()` (`MindControl`), `orders()` (`OrderControl`) — 100% обратная совместимость, 0 аллокаций в `CompanionEntityView`.
  - Локализация (`en_us.json` + `ru_ru.json`): добавлены `message.soulmate.order_started` и `message.soulmate.order_cancelled`, подключены в `CompanionEntity`.
- **Проверка:**
  - JUnit 5: **68 тестов** (+6 в `CognitiveBrainTest`) — **`BUILD SUCCESSFUL`**.
  - Полный живой прогон Minecraft 26.3 (`.\gradlew.bat build runClientGameTest --no-daemon`): **`BUILD SUCCESSFUL`** (3m 4s, 0 ошибок мода) — подтверждены `[BrainV2GameTest]` (`branch=soulmate:utility_autonomy`, `mood=0.65`, `trust=33.0`, живая `recentMemory`, и сохранение `trust=33.0` через перезаход в мир).

### Хотфикс #19: Устранение многосекундных заминок при рубке/добыче и подборе дропов
- **Причины (по видео пользователя `00:10–00:13` и `00:21–00:27`):**
  1. `CollectDropsNode` не обрабатывал `PathStepStatus.ARRIVED` и не фильтровал дропы, лежащие неподвижно на листве выше `entity.getY() + 2.5`, из-за чего Друг мог стоять `75–110` тиков (`3.75–5.5` сек) до таймаута.
  2. `BudgetedBlockScanner` проверял всего `192` блока за BT-тик (раз в 4 тика), тратя ~80% бюджета на пустой воздух — поиск соседнего дерева в 6–8 блоках занимал 2–5 секунд стояния.
  3. Между шагами активного приказа `BehaviorTreeRunner` тикал раз в 4 тика (5 Hz), а `DepositOrOfferItemsNode` ждал `16` тиков после броска.
- **Фикс:**
  - `BudgetedBlockScanner`: кэш `LevelChunk` + `LevelChunkSection.hasOnlyAir()`, пропуск пустого воздуха без расхода бюджета, `DEFAULT_BUDGET = 1024` непустых блоков с жёстким потолком `0.6 мс` (`600_000 ns`).
  - `WorldPerceptionService.findNearestCollectibleDrop`: игнорирует неподвижные (`onGround()`) дропы выше `entity.getY() + 2.5`.
  - `CollectDropsNode`: обрабатывает `ARRIVED`, добавлен детектор простоя (`16` тиков, не срабатывает при спуске по собственному столбу `isStandingOnOwnScaffold`), `WAIT_FOR_FALL_TICKS = 10L`, мгновенный выход `SUCCESS` если больше нет дропов.
  - `BehaviorTreeRunner`: адаптивный 2-тиковый LOD (`10 Hz`) при активном приказе/просьбе рядом с владельцем; `ChopWoodTask` сразу переходит к доставке при достижении `targetCount`; `DepositOrOfferItemsNode` поворачивается к игроку по Look-Before-Act перед броском и сокращает паузу после броска до `6` тиков.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL` в 2m 50s** (-24 сек на прогоне!), **69 JUnit 5 тестов** (+1 в `CognitiveBrainTest`) + все живые сценарии MC 26.3, 0 ошибок мода.

### Хотфикс #20: Безопасный бой с криперами (отскок/кайтинг), автоэкипировка оружия и мгновенная выдача брёвен
- **Проблемы (по видео пользователя `00:15–00:17` и `00:23–00:26`):**
  1. Друг агрил мирного крипера в стороне (даже при игроке в креативе), вставал вплотную и взрывался прямо в лицо, а также бил захардкоженным уроном `4.0f` без выбора меча/топора.
  2. После рубки последнего бревна, даже когда все `targetCount` брёвен уже лежали в рюкзаке, `ChopWoodTask` запускал лишний цикл `CollectDropsNode` (~1.5–2 сек паузы).
- **Фикс:**
  - `WorldSituationSampler.shouldDefendAgainst`: не провоцирует мирных криперов дальше `4` блоков, если они ни на кого не нацелены и не шипят (особенно в креативе/спектаторе).
  - `WorldInteractionService.assistOwnerAgainstHostiles`: при шипении крипера (`getSwellDir() > 0 || isIgnited()`) мгновенно отбегает на `6.5` блоков назад (сбивая взрыв); при ударе по криперу даёт отбрасывание `knockback(0.65, ...)` и сразу отступает; автоматически экипирует лучшее оружие из рюкзака (`InventoryComponent.equipBestWeapon` + `ItemPolicy.weaponAttackDamage` через `Attributes.ATTACK_DAMAGE`) и использует Look-Before-Act.
  - `ChopWoodTask`: при уже собранной квоте брёвен (и не стоя на столбе) сразу переходит к `deliverDirectStep` (`ReturnToOwnerNode` → `DepositOrOfferItemsNode`) без паузы.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (69 JUnit 5 тестов + полный живой прогон MC 26.3, 0 ошибок мода).

### Хотфикс #21: Устранение дедлока доставки (`2.4`/`2.5`) и переработка охоты в `FindFoodTask`
- **Причины (по видео пользователя с поиском еды):**
  1. `CompanionEntityView.navigateToOwner` останавливал A* в `2.5` блоках от владельца, а `ReturnToOwnerNode` ждал `<= 2.4` блока — из-за этого в конце приказов Друг стоял прямо перед игроком 6–9 секунд до таймаута `teleportNearOwner()`.
  2. В `FindFoodTask` животное искалось по статической точке `activeTarget.pos()`, после 1-го удара (5 HP из 10) лопатой раненая свинья убегала, а Друг тут же включал `collectingDrops` и сбрасывал цель; после 3 промахов задача сдавалась с половиной еды.
- **Фикс:**
  - `CompanionEntityView.navigateToOwner`: радиус остановки A* снижен до `2.0`; `ReturnToOwnerNode`: эффективный порог доставки `>= 2.8` + страховка `12` тиков на `<= 3.2`; `GiveRequestedItemNode`: Look-Before-Act + `CATCH_WAIT_TICKS = 6L`.
  - `CompanionView.findLivingEntityPos` + `FindFoodTask`: живое преследование движущихся животных с добиванием раненой цели до смерти, сброс `startingEdibleCount` в `onStop()`, мгновенная проверка видимых животных в радиусе 12 блоков в `WorldPerceptionService.findSafeFoodTarget`.
  - `WorldInteractionService.huntWildFoodTarget`: автоэкипировка лучшего оружия (`equipBestWeapon`), Look-Before-Act (`focusAndAim`), урон по `Attributes.ATTACK_DAMAGE` (`>= 5.0f`) и дальность удара `3.4` блока.
- **Проверка:** живой прогон `runClientGameTest` пройден за рекордные **`2m 37s`** (0 ошибок мода) + `.\gradlew.bat build compileGametestJava --no-daemon` **`BUILD SUCCESSFUL`** (все **70 JUnit 5 тестов**).

### Завершение Мозга v2 — Фазы B, C и D (Язык тела, POI/укрытия, 4 живых импульса и полная живая верификация)
- **Фаза B (Восприятие + Язык тела):**
  - Добавлены `PointOfInterest` (`CAMPFIRE`, `WORKSTATION`, `BED`, `FLOWER`, `CHEST`, `SHELTER`) и `CompanionEmote` (`GREET_CROUCH`, `WAVE`, `HAPPY_HEART`, `ALERT`, `RELIEF`), расширены `WorldSituation` и `BodyControl.emitEmote(...)`.
  - Реализован `BodyLanguageController` (`20 Hz`): двойное приседание-приветствие + частицы эмоций, точный `20 Hz` детектор двойного `Shift-Shift` владельца (`CrouchGreetingDetector`), спокойная экипировка факела/фонаря в темноте (`InventoryComponent.equipTorchIfPresent`).
  - `WorldSituationSampler`: синхронная O(1) проверка физической крыши по `Heightmap.Types.MOTION_BLOCKING` (`isUnderPhysicalRoof`), раздельный статус дождя (`level.isRaining()`) и крыши (`underRoof`), поиск ближайших POI и сухих укрытий.
- **Фаза C (Живые автономные `UtilityImpulse`, 1 класс = 1 привычка):**
  - `SocialGreetingImpulse`: отвечает на `Shift-Shift` владельца двойным приседанием, взмахом, сердечками, голосом `GREETING`, ростом `trust (+1.5)` и `mood (+0.10)`.
  - `CareForOwnerImpulse`: сам подходит к раненому/голодному владельцу, кидает 1 порцию еды по Look-Before-Act с локализованным `message.soulmate.care_food` (`ru_ru.json` / `en_us.json`).
  - `ShelterImpulse`: в дождь забегает под ближайшую крышу рядом с владельцем (цель на уровне глаз `shelterPos.y() + 1`, мягко уступает `CompanionFollowImpulse`, если игрок уходит дальше).
  - `CuriosityImpulse`: в спокойное время рядом с базой кратко осматривает ближайший POI (`cooldown = 400` тиков).
  - Все 4 импульса зарегистрированы через `SoulMateCoreAddon` без правок ядра.
- **Фаза D (Верификация в живом MC 26.3):**
  - JUnit 5: **72 теста** (+2 блока тестов в `CognitiveBrainTest` для Фаз B и C) — **`BUILD SUCCESSFUL`**.
  - Живой `.\gradlew.bat build runClientGameTest --no-daemon`: **`BUILD SUCCESSFUL` за `2m 23s`** (0 ошибок мода) — подтверждены `CareForOwnerImpulse` (`[Luna] Here, have a bite to recover!`), реальное клиентское `Shift-Shift` приветствие (`GREETED_OWNER`, рост `trust` до `35.5`), укрытие от дождя (`SHELTERED_FROM_RAIN`) и сохранение `trust=35.5` через перезаход в мир.

### Хотфикс #22: Устранение закручивания в воздухе при прыжках (`STEP_UP` / `JUMP_GAP`)
- **Причина (по видео пользователя `00:24–00:25`):** при перелёте центра целевой клетки в воздухе (до `onGround()`) `MoveControl` получал пройденный центр `(tx, tz)` уже позади Друга и резко крутил корпус на 180° со скоростью `32°/тик`.
- **Фикс:**
  - `TravelStepHandler`: добавлен `steerForwardInAir(...)` — в воздухе рядом с точкой приземления (`≤ 0.65–0.75` блока) руление направляется вперёд на следующий шаг маршрута (или по вектору скорости), а не назад в пройденный центр.
  - `CompanionEntity`: в `MoveControl.rotlerp` скорость поворота в воздухе (`!onGround() && !isInWater()`) ограничена до `8°/тик` (на земле осталась `32°/тик`).
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL`** (72 JUnit 5 теста + полный живой прогон MC 26.3, 0 ошибок мода).

### Хотфикс #23: Устранение разворота на 180° сразу после приземления (`JUMP_GAP` / `STEP_UP` / `DROP_DOWN`)
- **Причина (по видео пользователя `00:25–00:26`):** после прыжка с разбега (`JUMP_GAP`) Друг перелетал центр целевой клетки на `~0.55` блока и приземлялся уже ближе к следующему шагу, но `AStarPathExecutor` требовал `<= 0.45` до пройденной клетки и не разрешал `passedIntoNext` для `JUMP_GAP` / `STEP_UP`, заставляя его развернуться на 180° назад, коснуться `0.45` и развернуться обратно.
- **Фикс (`AStarPathExecutor`):** разрешён `passedIntoNext` после приземления (`onGround()`) для `JUMP_GAP` / `STEP_UP` (радиус `1.50` для `JUMP_GAP` / `DROP_DOWN`) и расширен радиус приземления `JUMP_GAP` до `0.72` (`STEP_UP` до `0.62`), когда следующий шаг — обычная ходьба.
- **Проверка:** `.\gradlew.bat build runClientGameTest --no-daemon` — **`BUILD SUCCESSFUL` за `2m 41s`** (72 JUnit 5 теста + полный живой прогон MC 26.3, 0 ошибок мода).

---

## 2026-12-07 — Мозг v2.1 (Фазы 1–5): Темп-матчинг + String-Pulling, Когнитивное ядро v2.1, Голод, Автоброня, Тактический отход и Режимы (`FOLLOW`/`STAY`/`ASSIST`)

Реализован и поэтапно проверен весь план `BRAIN_V2_1_DESIGN.md`:
- **Фаза 1 (Движение без отставания и сглаживание маршрута):**
  - `FollowOwnerNode` + `CompanionFollowImpulse`: синхронизация темпа (`computePaceMatchedSpeed`: спокойный шаг при ходьбе, до `1.29` / `~5.83 бл/с` при спринте владельца с порогом старта `3.5` блока без стартовой паузы и перестроением раз в `6` тиков).
  - `CompanionNavigationService`: упреждение цели `projectOwnerLeadTarget` на `1.8` блока по вектору бега игрока (при безопасной проходимой клетке) и снижение порога дрейфа до `4` блоков².
  - `TravelStepHandler` + `AStarPathExecutor`: плоский LOS String-Pulling (`findFlatStringPullIndex` до 4 шагов вперёд с запасом ширины тела `0.28` блока), потолок `MAX_SPEED_MODIFIER = 1.30` при сохранении плавного `STEP_UP_MAX_SPEED = 1.04`.
- **Фаза 2 (Расширяемое когнитивное ядро v2.1):**
  - 3-канальное семантическое состояние тела `ExpressionState` (`Posture` + `Gesture` + `ExpressionMood`, битовая упаковка в один `EntityDataAccessor<Integer>` в `CompanionEntity` без лишних пакетов — готовый мост для будущего 3D-движка анимаций Этапа 7).
  - Fluent DSL `PatternBuilder` для многошаговых сценариев с Look-Before-Act, таймаутами и авто-сбросом `Posture.NEUTRAL` в `onStop()`.
  - Шина микро-реакций `BrainEventBus` + `ReactionRuleRegistry` с глобальным и по-правиловым анти-спамом.
  - 20 Hz `OwnerBehaviorTracker` (`afkTicks`, `heldCategory`, `repeatedJumpCount`), категории `ImpulseCategory` + `PersonalityProfile` в `UtilityDirector`, пространственная память базы `SpatialMemory` (`BED > WORKSTATION > CHEST > CAMPFIRE`).
- **Фаза 3 (Механики, Голод, Автоброня, Боевой отход):**
  - Реестр периодических механик `CompanionMechanicRegistry` + `SoulMateRegistries.registerMechanic(...)`.
  - `VitalsComponent` (`foodLevel 0..20`, `saturation`, `exhaustion`, сохраняется в NBT и `CompanionRecord`) + `HungerMechanic` (расход от бега/работы, регенерация HP при `>= 18`, `ExpressionMood.HUNGRY` при `<= 6`) + `EatWhenHungryImpulse` (питание из рюкзака при `<= 14`) + критический приоритет в `SurvivalNode` при `<= 4`.
  - `AutoArmorMechanic` + `ItemPolicy.armorSlotFor/scoreArmor` + `InventoryComponent.equipBestArmor`: автоматическая экипировка лучшей брони из рюкзака в `HEAD/CHEST/LEGS/FEET` с возвратом старой брони в сумку.
  - Тактический отход и отхил в `ProtectOwnerImpulse`: при HP `< 40%` и наличии еды отступает к владельцу, ест и возвращается в бой.
- **Фаза 4 (Режимы `CompanionStance`: `FOLLOW` / `STAY` / `ASSIST`):**
  - `CompanionStance` с сохранением в NBT сущности и `CompanionRecord`, `StayNearAnchorImpulse` (удерживает в радиусе 8 блоков от точки ожидания; в `STAY` Друг не следует и не телепортируется даже при смене измерения), буст `+0.10` к проактивным импульсам в `ASSIST`.
  - Пакет `SetStanceC2SPayload`, обновлённый `OpenCompanionMenuS2CPayload` (передаёт `stance` и `foodLevel`), кнопка переключения режима и строка `Food: X/20` в `CompanionMenuScreen`, команда `/companion stance <follow|stay|assist>`, локализация `ru_ru.json` / `en_us.json`.
- **Фаза 5 (Полная живая верификация в MC 26.3):**
  - **JUnit 5:** **77 тестов** — **`BUILD SUCCESSFUL`**.
  - **Реальный клиент (`.\gradlew.bat build runClientGameTest --no-daemon`):** **`BUILD SUCCESSFUL` за `2m 43s`** (0 ошибок мода) — подтверждены голод + `EatWhenHungryImpulse` (`10 -> 18/20`), `AutoArmorMechanic` (надел `DIAMOND_CHESTPLATE`), `SpatialMemory` (запомнил `CRAFTING_TABLE`), `CompanionStance.STAY` (остался на якоре при уходе игрока на 35 блоков) → `FOLLOW` (догнал игрока) → `/companion stance assist`, а также полная сохранность `trust=35.5`, `food=18/20`, `stance=ASSIST` и алмазной брони после перезахода в мир.

---

## 2026-12-07 — Мозг v2.2 (Фазы 1–4): Полировка 3D A*, Тактика боя, Личное пространство, Пауза/Возобновление задач и Mini-GOAP

Реализован и полностью проверен план `BRAIN_V2_2_DESIGN.md` (пункты 1, 2, 3, 5, 6, 7, 8, 9, 10):
- **Фаза 1 (3D A* & Навигация):**
  - `DynamicPathPenalties` + `TerrainView.extraPenaltyAt`: временная карта штрафов застреваний (TTL 200 тиков, заполняется из `AStarPathExecutor` при `NEEDS_REPLAN`) + Threat-Weighted A* вокруг криперов в `MinecraftTerrainView`.
  - `PathResult.Status.PARTIAL` (`Best-Partial-Path`): на дальних маршрутах (`startH >= 18`, прогресс `>= 4` блока) A* возвращает промежуточный путь к лучшей границе вместо отказа, сохраняя строгий `UNREACHABLE` для закрытых помещений и недоступных крыш.
  - Безопасный прыжок со скалы `4..10` блоков в глубокую воду (`>= 2` блока) в `FluidAndClimbRule`; попутно исправлен скрытый баг в `VerticalParkourRule` (`!ctx.inWater()` на `STEP_UP`), благодаря чему выход из воды на берег теперь всегда выполняется через `MoveStep.Kind.SWIM` и `CompanionSwimController`.
- **Фаза 2 (Тактический и пространственный интеллект):**
  - `PersonalSpaceSolver`: выбор «вежливой» боковой/задней фланговой точки (`±85°..155°`, `reach=0.85`) при спокойном свободном следовании на суше (не мешает доставке лута и плаванию); расширение `ReflexPerceptionService` на уход с конуса прицела при натянутом луке/арбалете и активном замахе (`isSwinging()`).
  - `ThreatEvaluator`: приоритетная оценка угроз (*бьющий владельца > шипящий крипер > крипер > стрелок > милишник*), боковой стрейф при сближении с `RangedAttackMob`, автоэкипировка `Items.SHIELD` в `OFFHAND` (`InventoryComponent.equipBestArmor`) и поднятие щита в `WorldInteractionService`.
- **Фаза 3 (Когнитивное планирование и устойчивость задач):**
  - `BtNode.onPause`: `PrioritySelectorNode` + `ActiveTaskBranchNode` ставят активный приказ на паузу при прерывании рефлексом/лечением без потери прогресса в `ChopWoodTask`, `MineBlocksTask` и `FindFoodTask`.
  - Мозговой TTL чёрный список недостижимых целей и память ресурсных точек в `SpatialMemory` / `SpatialMemoryView`.
  - Умный резерв рюкзака в `InventoryComponent.transferCollectedToOwner` (`RESERVE_EDIBLE_ITEMS = 4`, `RESERVE_SCAFFOLD_BLOCKS = 8`).
  - Mini-GOAP резолвер `WorldInteractionService.tryAcquireToolFromNearbyChest`: при нехватке инструмента `MineBlocksTask` забирает подходящий инструмент из известного сундука базы (`SpatialMemory`) или выводит локализованную подсказку `message.soulmate.missing_tool`.
- **Фаза 4 (Верификация в живом MC 26.3):**
  - **JUnit 5:** **82 теста** — **`BUILD SUCCESSFUL`**.
  - **Реальный клиент (`.\gradlew.bat build runClientGameTest --no-daemon`):** **`BUILD SUCCESSFUL` за `2m 41s`** (0 ошибок мода) — подтверждены автоэкипировка щита (`shield=true`), Mini-GOAP подбор `IRON_PICKAXE` из сундука базы и добыча `minecraft:iron_ore`, чистый выход из реки, регрессия всех этапов 1–4 + Brain v2/v2.1 и персистентность после перезахода в мир (`trust=36.5`, `food=18/20`, `stance=ASSIST`, `shield=true`, `count=1`).


---

## 2026-12-13 — Полный аудит и исправление багов (Фазы 0–4: P0–P3)

- **Методология:** Architect (`pro`) + Coder (`Neon`) по скиллу `architect-coder` на базе аудитов из `audit, docs, issues/`.
- **Фаза 1 (P0):** `CompanionItemsSnapshot` + `stayAnchor` в `CompanionRecord` (сохранность рюкзака и 6 слотов экипировки при смерти/выгрузке/`STAY`, анти-дюп); fail-safe `MemoryStore` + версионирование схем + reentrancy-очередь; защита `SkinValidator` от PNG-бомбы через `ImageReader`; `WorldPermissionService` (`GameRules.MOB_GRIEFING`, spawn protection, `mayInteract`, `PlayerBlockBreakEvents.BEFORE`, защита контейнеров/чужого дропа/воронок), теги `#soulmate:path_breakable` (включая `minecraft:grass_block` — в MC 26.3 не входит в `#minecraft:dirt`!) и `#soulmate:mine_denylist`, `allowTerrainModification = false` по умолчанию.
- **Фаза 2 (P1):** `PacketRateLimiter` на всех C2S (`PROTOCOL_VERSION = 3`), асинхронный `ServerSkinStorage` с дисковыми квотами и рассылкой `PlayerLookup.tracking`; ограничения дистанции/измерения для сумки, соблюдение `respawnAtGameTime` в `recallCompanion`, OP-права `Permissions.COMMANDS_GAMEMASTER` (с null-safe `getServer()` для `ClientboundCommandsPacket`); `/companion dismiss|summon` + кнопка отказа в `OnboardingScreen`; фиксы утечек OpenAL (`CustomVoiceAudioPlayer`) и `AsyncSkinManager`; `GlobalPathingBudget` + лимиты сканеров ≤ 256 проверок; клиентский `mobInteract` (`SynchedEntityData` `ownerUuid`), защита от friendly-fire владельца, безопасный спавн.
- **Фаза 3 (P2):** вытеснение вех в `LongTermMemory`, дедупликация в окне и защита важных событий в `EpisodicMemory`, дрейф `mood`, учёт `placedBlocks` в `AStarPathfinder`, `freeze()` реестров, `AutoCloseable`-отписка в `SoulMateEvents`, выделение `WorldChestToolService`, фикс папок голосов с пробелами/регистром, `Locale.ROOT`, `BehaviorTreeRunner.wakeUp()`, ленивый `UtilityDirector.debugSummary()`.
- **Фаза 4 (P3):** полная i18n команд/сумки/экранов (`en_us`/`ru_ru`), Tab-Complete для `/companion task` и `/companion ask`, `LocalizationParityTest`, `.github/workflows/build.yml` (JDK 25), синхронизация `STATUS.md` и `MODLOG.md`.

---

## 2026-12-13 — Пост-`db1ef64` аудит и харденинг (Waves 1–4)

- **Wave 1 (P0):** безопасный `teleportForFollow` / `findSafePosNear` (отказ при полёте на элитрах, `SPECTATOR`, `STAY` или отсутствии безопасной клетки), локальный выход из опасности с сохранением `STAY` и тушением огня у воды без петли телепорта (`CompanionEntityView`), `TreeStructureClassifier` (защита бревенчатых домов), `LivestockEnclosureDetector` + безопасная зона 24 блока вокруг `homeAnchor`/`stayAnchor`, игнорирование именованных и непровоцированных нейтральных мобов (`WorldSituationSampler`), защита союзников/игроков/жителей/питомцев на линии огня лука (`WorldInteractionService`).
- **Wave 2 (P1):** постоянная проверка `isSafeForPassivePickup`, `UseBlockCallback` в `WorldPermissionService` (`canInteractBlock` / `canPlaceBlock`) и `DoorGateStepHandler`, `allowUnrememberedChestBorrowing = false` + возврат позаимствованного инструмента обратно в базовый сундук после `MineBlocksTask` (`WorldChestToolService`), запрет ломать `BlockEntity` и расширенный `mine_denylist.json`, `IdentifierArgument.id()` + `greedyString()` в `CompanionCommands` + подсказка `/companion summon`, `SkinRequestStatusS2CPayload` (`PROTOCOL_VERSION = 4`) + 10с TTL в `AsyncSkinManager` + предупреждение о несовпадении протокола, персистенция `TaskQueueComponent.Snapshot` в `CompanionEntity`, безопасная кнопка `Cancel` и двухшаговое подтверждение `Dismiss` в `OnboardingScreen`, `#soulmate:companion_forbidden_food` + `DataComponents.USE_REMAINDER`, полная локализация внутренних сообщений задач и запросов (`en_us`/`ru_ru`), удаление дубля проверки `isDismissed()` в `WorldCompanionManager`.
- **Wave 3–4 (P2–P3):** честный пересев урожая со списанием семени из фактического дропа, `SELF_THROWN_IGNORE_TICKS = 1200`, кулдаун ближнего боя `10` тиков + честный расчёт урона без завышенных порогов + `EnchantmentHelper.modifyDamage` / `doPostAttackEffectsWithItemSource`, добавлен `README.md`, синхронизированы `ARCHITECTURE.md`, `STATUS.md`, `MODLOG.md`.
- **Верификация:** `.\gradlew.bat build compileGametestJava --no-daemon` (16 наборов, **109 JUnit 5 тестов**, 0 ошибок) и `.\gradlew.bat runClientGameTest --no-daemon` (**`BUILD SUCCESSFUL`**, 0 ошибок мода).

---

## 2026-12-13 — Харденинг по разбору `SoulMate_minusy.md` (Волны А, Б, В)

- **Волна А (#2, #4, #7):** добавлен `DeathLootProtectionTracker` (`ServerLivingEntityEvents.AFTER_DEATH`, защита зоны смерти и ownerless `ItemEntity` от чужих компаньонов), убран побочный вызов `UseBlockCallback` из `WorldPermissionService.canPlaceBlock`/`canInteractBlock`, добавлен `WorldCompanionManager.resolveExistingCompanion` и переведены C2S-хендлеры `SoulMateNetworking` и команды `CompanionCommands` (соблюдение `autoSpawnOnJoin = false`).
- **Волна Б (#1, #8, #5):** персистенция `task_queues` отдельным полем `SavedData` в `WorldCompanionManager` (`TaskQueueComponent.Snapshot.MAP_CODEC`, сохраняя 16-польный лимит `CompanionRecord`), разделён `CompanionNavigationService.Reachability` (`REACHABLE / UNREACHABLE / BUDGET_EXHAUSTED`), полная локализация названий/описаний/параметров в `CompanionMenuScreen` через `Component.translatableWithFallback` + `plainSubstrByWidth` (`en_us`/`ru_ru`).
- **Волна В (#6, #3, #11, #10):** честная веха `creeper_save` только после завершения столкновения при выжившем владельце (`CompanionBrain.trackPendingCreeperEncounter`/`resolvePendingCreeperEncounter`), `BuildingStructureGuard` для защиты жилых построек в `mine_blocks`, консолидация проверок опасных блоков и клеток стояния в единый `TerrainSafetyHelper`, рефакторинг `WorldCompanionManager.spawnNewGeneration` на `SpawnSpec`.
- **Верификация:** `.\gradlew.bat build compileGametestJava --no-daemon` (**113 JUnit 5 тестов**, включая `MinusyFixesTest`, 0 ошибок) и `.\gradlew.bat runClientGameTest --no-daemon` (**`BUILD SUCCESSFUL in 3m 17s`**, 0 ошибок мода).
