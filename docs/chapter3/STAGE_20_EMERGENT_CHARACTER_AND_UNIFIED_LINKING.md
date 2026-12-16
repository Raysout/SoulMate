# Этап 20: Эмерджентный характер, удаление ручного выбора и Единая шина `CharacterTraitBus`

**Цель этапа:** Полностью убрать ручной выбор характера и пресеты (из онбординга, сетевых пакетов и `PsycheUiTab`). Сделать так, чтобы характер Друга **органически формировался с нуля (`Tabula Rasa`)** под влиянием каждого мелкого действия игрока и мира через единую шину `CharacterTraitBus` с 3-слойной анти-спам математикой баланса (асимптотическое насыщение, дневное привыкание, дневной потолок дрейфа).

---

## 1. Полное удаление ручного выбора характера

1. **Удалить файл:** `src/main/java/com/soulmate/network/SaveCharacterAxesC2SPayload.java`.
2. **`SoulMateNetworking.java`:** Удалить регистрацию и обработчик `SaveCharacterAxesC2SPayload` (около строки 381).
3. **`OnboardingScreen.java`:**
   - Убедиться, что при создании Друга настраиваются **только имя, внешность/скин, пол и голос** — никаких кнопок/шагов выбора характера.
   - Новые Друзья всегда рождаются в состоянии **`CharacterAxes.TABULA_RASA = new CharacterAxes(0.0f, 0.0f, 0.0f, 0.0f)`** («Чистый лист»).
4. **`PsycheUiTab.java` (редизайн «Душа» v2 — Read-Only Эмерджентная карточка):**
   - Полностью удалить 4 кнопки ручных пресетов характера (`lines 78–111` и вызовы `SaveCharacterAxesC2SPayload`).
   - Вместо блока выбора пресетов отобразить:
     1. **Эмерджентный архетип** (вычисляется динамически из 4 осей и 6 производных качеств, например: *«Чуткий Хранитель»*, *«Смелый Следопыт»*, *«Уютный Хозяин»*, *«Гордый Одиночка»*, *«Неутомимый Труженик»*, *«Замкнутый Скептик»*, *«Становление личности»* при `|axes| < 0.15`).
     2. **6 Производных качеств (Derived Quality Chips)** с прогресс-барами `0..100%` и тултипами:
        - `Верность` (`LOYALTY`)
        - `Терпение` (`PATIENCE`)
        - `Самостоятельность` (`AUTONOMY`)
        - `Любознательность` (`INQUISITIVENESS`)
        - `Боевой дух` (`FIGHTING_SPIRIT`)
        - `Домовитость` (`DOMESTICITY`)
     3. **Блок «Что сформировало характер»**: топ-3 главных жизненных драйвера за всё время (с иконками `+` / `-`, например: *«+ Защита в бою (×14)»*, *«+ Совместный уют у дома (×9)»*, *«− Обидные удары по своим (×3)»*).
   - Сохранить 4 биполярные оси (`Доброта ↔ Жёсткость`, `Смелость ↔ Осторожность`, `Общительность ↔ Замкнутость`, `Трудолюбие ↔ Беззаботность`) и сетку из 12 эмоций с подробными тултипами (*«Почему возникла» + «Как повлиять»*).

---

## 2. Единая шина `CharacterTraitBus` и 28 микро-стимулов (`TraitStimulus`)

Создать в `src/main/java/com/soulmate/ai/mind/emotion/`:

### 2.1 `TraitStimulus.java` (Enum из 28 конкретных микро-источников)
Каждый стимул несёт базовые векторы сдвига по 4 осям `(warmth, courage, sociability, diligence)`, 6 качествам и целевым эмоциям (`EmotionType`), а также флаг `isNegative`:

| Категория | Стимулы (`TraitStimulus`) | Куда подключать хук |
|---|---|---|
| **Труд и задачи** | `TASK_COMPLETED`, `TASK_OVERWORKED_BURNOUT`, `TASK_CANCELLED_ABRUPT`, `PROACTIVE_COOP_JOINED`, `OBSERVATIONAL_LEVEL_UP` | `CompanionEntityView.completeActiveTask/failActiveTask`, `WorldCompanionManager.cancelOrders`, `ProactiveCoopImpulse`, `ProgressionAndHomeService` |
| **Бой и опасность** | `OWNER_RESCUED_CRITICAL`, `COMBAT_VICTORY`, `COMBAT_HEAVY_DAMAGE`, `COMPANION_DIED`, `HAZARD_SURVIVED`, `FRIENDLY_FIRE_HIT` | `ProtectOwnerImpulse`, `CompanionEntity.hurtServer/die`, `SurvivalBranchNode`, `ContextualReactionService` |
| **Взаимодействия** | `TACTILE_GENTLE`, `TACTILE_ANNOYED`, `CUTSCENE_WARM`, `CUTSCENE_APOLOGY_ACCEPTED`, `CONSENT_RESPECTED`, `CONSENT_DECLINED_GENTLY` | `InteractionDirector` (Этап 22), `ConsentPromptManager` (Этап 24) |
| **Забота и еда** | `GIFT_CHERISHED`, `GIFT_REVOKED`, `SHARED_MEAL`, `FED_WHEN_HUNGRY`, `LEFT_HUNGRY_LONG` | `CompanionEquipmentMenu`, `ToggleGiftC2SPayload`, `HungerMechanic` |
| **Диалог и внимание** | `CHAT_PRAISE`, `CHAT_SCOLD_INSULT`, `LONG_STAY_NEGLECT`, `EYE_CONTACT_WARM` | `DialogueService`, `EmotionDecayMechanic`, `PlayerActionReactionTracker` |
| **Дом и мир** | `HOME_NIGHT_RESTED`, `BIOME_DISCOVERED`, `REACTION_SHARED_WONDER` | `HomeComfortImpulse`, `ContextualReactionService` |

### 2.2 3-слойная математика баланса (анти-спам + органический рост)

Хранится внутри `EmotionPersonalityMemory` (**схема v2**, обратно совместимая со схемой v1 через значения по умолчанию при загрузке):

1. **Слой 1 — Асимптотический демпфер насыщения** (чем ближе ось $a \in [-1, 1]$ к пределу, тем труднее её сдвинуть дальше; смена направления/искупление работает чуть охотнее):
   $$\Delta_{\text{sat}}(a, \delta) = \begin{cases} \delta \cdot (1 - |a|^{1.6}) & \text{если } \operatorname{sign}(\delta) = \operatorname{sign}(a) \\ \delta \cdot (1 + 0.35|a|) & \text{если } \operatorname{sign}(\delta) \neq \operatorname{sign}(a) \end{cases}$$
2. **Слой 2 — Дневное привыкание к однотипному стимулу** (для каждого `TraitStimulus` ведётся счётчик повторений $n_s$, который умножается на `0.5` каждые игровые сутки `24000L` тиков по `WorldClock`):
   $$w_{\text{hab}}(n_s) = \frac{1}{1 + 0.85 \cdot n_s}$$
   - 1-е объятие за день даёт `100%` эффекта, 2-е — `54%`, 5-е — `22%`, 10-е — `11%`.
3. **Слой 3 — Суточный потолок скорости изменения оси (Per-Day Axis Velocity Cap):**
   - За одни игровые сутки (`24000t`) суммарный сдвиг любой из 4 осей не может превышать `|dailyAxisDelta[axis]| <= 0.12f * config.personalityDriftRate()`.
   - **Результат баланса:** спам 50 объятий или 50 ударов за 2 минуты **не может** сломать или мгновенно заполнить характер (`< 0.12` сдвига за день). Зато за **10–25 разнообразных игровых дней** (совместная добыча, защита, забота, дом, путешествия) характер плавно и достоверно раскрывается в уникальный архетип (`> 0.45..0.85`).

### 2.3 Прямое влияние характера и качеств на все подсистемы
- **`OrderAcceptancePolicy`:** высокий `PATIENCE` + `LOYALTY` снижает шанс отказа от рутинных задач; низкая `warmth` + высокий `OFFENDED` делает тон колким/сухим; высокий `AUTONOMY` усиливает частоту проактивной помощи (`ProactiveCoopImpulse`).
- **`ProtectOwnerImpulse` и бой:** высокий `FIGHTING_SPIRIT` + `courage` увеличивает радиус перехвата мобов и порог отступления; осторожный Друг предупреждает раньше и держит дистанцию.
- **`EmotionAwareReplyComposer`:** подбирает тон (`WARM`, `PLAYFUL`, `SHY_CAUTIOUS`, `COLD_OFFENDED`, `BRAVE_PROUD`) на основе не только 12 эмоций, но и вычисленного архетипа.
- **`HomeComfortImpulse`:** высокий `DOMESTICITY` заставляет Друга чаще возвращаться к очагу и прибираться в сундуках дома.

---

## 3. Сетевая синхронизация и UI

- Расширить `PsycheUiSection` (в `CompanionDataSectionRegistry`) полями:
  - `archetypeKey` (строковый ключ локализации архетипа)
  - `qualities` (`Map<String, Float>` — 6 качеств `0.0..1.0`)
  - `topDrivers` (список из 3 `FormativeDriver(stimulusKey, count, positive)`)
- Добавить локализацию всех архетипов, 6 качеств, 28 названий драйверов и тултипов в `en_us.json` и `ru_ru.json`.

---

## 4. Критерии приёмки и тесты (DoD)

1. Создать `src/test/java/com/soulmate/mind/Stage20EmergentCharacterBalanceTest.java`:
   - Проверяет, что новый Друг стартует с `CharacterAxes.TABULA_RASA` (`0, 0, 0, 0`).
   - **Анти-спам тест:** 50 подряд вызванных `CUTSCENE_WARM` в один игровой день дают суммарный сдвиг оси строго `<= 0.12f` (проверка привыкания + дневного потолка).
   - **Тест органической эволюции:** симуляция 15 разнообразных игровых дней (ветка А: бой + защита + исследования vs ветка Б: дом + подарки + уют + забота) формирует 2 статистически разных архетипа со сдвигом осей `>= 0.45f`.
   - Проверяет персистентность схемы v2 (`Codec` round-trip) и обратную совместимость загрузки старого сохранения v1.
   - Проверяет отсутствие `SaveCharacterAxesC2SPayload` в проекте.
2. `.\gradlew.bat build` — **BUILD SUCCESSFUL**, `checkApiIsolation: PASS`.
3. В клиенте: при создании нового Друга нет выбора характера; во вкладке `[K] -> Душа` нет кнопок пресетов, отображаются архетип, 6 качеств и топ-3 драйвера характера.
