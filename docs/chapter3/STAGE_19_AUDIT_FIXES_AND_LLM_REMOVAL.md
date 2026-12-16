# Этап 19: Чистка аудита, полное удаление LLM / API и `ChatUiTab`

**Цель этапа:** Полностью удалить из мода весь код, сетевые пакеты, настройки, команды и UI, связанные с внешними LLM/HTTP API и вкладкой «Чат» в `[K]`. Перевести `DialogueService` на мгновенную синхронную работу (`< 0.5 ms` на главном потоке) исключительно через `CompositionalNluEngine` + `OfflineFallbackProvider` + `EmotionAwareReplyComposer` (с сохранением публичного Addon SPI `com.soulmate.api.dialogue.*` для сторонних аддонов).

**Сетевой протокол:** Повысить `SoulMateNetworking.PROTOCOL_VERSION` с `16` до **`17`**.

---

## 1. Точный список файлов на удаление

Удалить следующие файлы без оставления «мёртвых» ссылок:

### `src/main/java/com/soulmate/core/dialogue/`
- `LocalLlmProvider.java`
- `OpenAiCompatProvider.java`
- `OpenAiCompatHttpHelper.java`
- `AiSecretResolver.java`
- `AiProviderAutoDetector.java`
- `DialogueToolSchemaBuilder.java`

### `src/main/java/com/soulmate/network/`
- `SaveApiKeyC2SPayload.java`
- `SetAiModeC2SPayload.java`
- `SendChatMessageC2SPayload.java`

### `src/client/java/com/soulmate/client/ui/tabs/`
- `ChatUiTab.java`
- *(Уже удалён в ходе аудита)* `SkillsUiTab.java` — проверить отсутствие.

### `src/test/java/com/soulmate/dialogue/`
- `AiProviderAutoDetectorTest.java`

---

## 2. Пошаговые изменения в коде

### 2.1 `DialogueService.java` (`src/main/java/com/soulmate/core/dialogue/DialogueService.java`)
- Удалить `ExecutorService`, `Semaphore`, `IN_FLIGHT`, `resolveAsync(...)`, `selectProviders(...)`, `shutdown()` и любые `CompletableFuture` / `java.net.http` импорты.
- Сделать метод `handlePlayerMessage(ServerPlayer player, String rawMessage)` **полностью синхронным** (`< 0.5 ms`):
  1. Проверить rate-limit (`PacketRateLimiter.Category.DIALOGUE`) и наличие Друга (учитывая статус `RESPAWNING` — текстовые реплики отвечают, приказы вежливо отклоняются).
  2. Вызвать `SoulMateEvents.fireBeforeDialogueTurn(...)` (уважать отмену из аддонов).
  3. Прогнать `rawMessage` через `CompositionalNluEngine.parse(rawMessage, config.dialogue().nluFuzzyTypoTolerance())`.
  4. Если NLU распознал намерение:
     - Выполнить действие через `IntentBridge` (приказ, просьба, вейпоинт, стойка) или `InteractionDirector` (для социальных команд вроде «обними», «дай пять»).
     - Сформировать эмоциональный ответ через `EmotionAwareReplyComposer` с учётом текущего `EmotionSnapshot`, `BondTier` и `OrderAcceptancePolicy`.
  5. Если NLU не распознал конкретное намерение:
     - Проверить, зарегистрировал ли сторонний аддон пользовательский `DialogueProvider` в `DialogueProviderRegistry` (кроме встроенного `soulmate:offline_fallback`). Если да — вызвать его.
     - Иначе мгновенно вызвать `OfflineFallbackProvider.reply(...)`.
  6. Отправить ответ игроку в игровой чат (`[ИмяДруга] ...`), записать реплику в `DialogueHistoryMemory` (в пределах `chatHistoryTurns`) и при наличии подходящего стимула (похвала/оскорбление/разговор) уведомить систему эмоций (в Этапе 20 — `CharacterTraitBus`).

### 2.2 `SoulMateMod.java`, `SoulMateCoreAddon.java`, `CompanionCommands.java`
- **`SoulMateMod.java`:**
  - Удалить вызов `AiSecretResolver.init(...)` и `DialogueService.shutdown()`.
  - Сохранить перехватчик чата `ALLOW_CHAT_MESSAGE` для обращений `@<ИмяДруга> <текст>`.
- **`SoulMateCoreAddon.java`:**
  - Удалить регистрации `LocalLlmProvider` и `OpenAiCompatProvider` из `DialogueProviderRegistry`.
  - Оставить единственную встроенную регистрацию: `OfflineFallbackProvider` (`soulmate:offline_fallback`).
- **`CompanionCommands.java`:**
  - Полностью удалить подветку `/companion ai ...` (`status`, `set-key`, `mode`, `test`).
  - Оставить и проверить работоспособность `/sm <текст>` и `/companion say <текст>`.

### 2.3 `SoulMateNetworking.java` и `SoulMateClientNetworking.java`
- Повысить `PROTOCOL_VERSION = 17`.
- Удалить регистрацию и обработчики `SaveApiKeyC2SPayload`, `SetAiModeC2SPayload`, `SendChatMessageC2SPayload`.
- Удалить `ChatUiSection` (если использовалась только для `ChatUiTab`) или оставить минимальную сводку последних реплик, если она нужна `JournalUiTab`.

### 2.4 `SoulMateClientUiBootstrap.java` и `CompanionMenuScreen.java`
- Удалить регистрацию `ChatUiTab` из `CompanionUiTabRegistry`.
- В меню `[K]` (`CompanionMenuScreen`) остаются **4 просторные вкладки**:
  1. `Обзор` (`OverviewUiTab`)
  2. `Душа` (`PsycheUiTab`)
  3. `Журнал` (`JournalUiTab`)
  4. `Облик` (`AppearanceUiTab`)
- Проверить ширину нижних табов в `en_us` и `ru_ru` — с 4 вкладками стрелки пагинации не должны появляться без аддонов, все подписи должны свободно помещаться без обрезки.

### 2.5 `SoulMateConfig.java` и `CompanionConfigScreen.java`
- В `SoulMateConfig.DialogueAndNluConfig` удалить все LLM/API поля (`aiMode`, `apiKey`, `apiBaseUrl`, `apiModel`, `localLlmUrl`, `localLlmModel`, `aiTimeoutMs`, `aiMaxTokens`, `aiTemperature`, `allowToolCalls` и т.п.).
- Оставить чистую запись:
  ```java
  public record DialogueAndNluConfig(
      boolean nluFuzzyTypoTolerance,
      int chatHistoryTurns,
      boolean proactiveGreetingOnJoin,
      boolean askConsentBeforeIntimateActions
  )
  ```
- **Обратная совместимость конфига:** при загрузке старого `config/soulmate.json` неизвестные поля `ai*` должны молча игнорироваться Gson-десериализацией без ошибок в логе.
- В `CompanionConfigScreen.java` очистить секцию 7 («Диалоги и NLU»): убрать поле ввода API-ключа, кнопку проверки подключения, переключатель режимов `API / LLM / Offline`; оставить тумблеры `nluFuzzyTypoTolerance`, `proactiveGreetingOnJoin`, `askConsentBeforeIntimateActions` и ползунок `chatHistoryTurns` (`4..32`).

### 2.6 Локализация (`en_us.json` и `ru_ru.json`)
- Удалить устаревшие ключи `screen.soulmate.tab.chat`, `config.soulmate.ai_*`, `command.soulmate.ai.*`.
- Добавить ключи новых опций конфига:
  - `config.soulmate.proactive_greeting_on_join`
  - `config.soulmate.ask_consent_before_intimate_actions`
- Обеспечить 100% паритет ключей между `en_us.json` и `ru_ru.json`.

---

## 3. Критерии приёмки и тесты (DoD)

1. Создать JUnit 5 тест `src/test/java/com/soulmate/dialogue/Stage19OfflineCleanNluTest.java`:
   - Проверяет статически (сканированием `src/main` и `src/client`), что `java.net.http` **не используется нигде**, кроме `AsyncSkinManager` (загрузка скинов Mojang).
   - Проверяет, что `DialogueProviderRegistry` содержит ровно 1 встроенный провайдер (`soulmate:offline_fallback`).
   - Проверяет, что `CompositionalNluEngine` + `OfflineFallbackProvider` обрабатывают приказы, взаимодействия и светские фразы синхронно за `< 1 ms` на запрос.
   - Проверяет безопасную загрузку устаревшего JSON-конфига со старыми полями `aiMode`/`apiKey` без исключений.
2. Запустить `.\gradlew.bat build` — **BUILD SUCCESSFUL**, `checkApiIsolation: PASS`, 0 предупреждений/ошибок в тестах.
3. Проверить в клиенте: меню `[K]` содержит 4 вкладки (без «Чат»), `@<Имя> привет` и `/sm добудь 16 дерева` работают мгновенно, `CompanionConfigScreen` секция 7 не содержит LLM-полей.
