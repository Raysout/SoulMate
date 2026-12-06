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
