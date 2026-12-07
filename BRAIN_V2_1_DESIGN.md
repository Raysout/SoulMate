# Brain v2.1 — План развития Мозга, Алгоритма движения и Механик SoulMate

> **Статус:** **ВЫПОЛНЕНО И ВЕРИФИЦИРОВАНО** (все 5 фаз завершены: **77 JUnit 5 тестов** + полный живой `runClientGameTest` в Minecraft 26.3 за `2m 43s`, 0 ошибок мода).

---

## Состав апгрейда (согласованный скоуп)

### A. Алгоритм движения и пространственная память
1. **Синхронизация темпа + упреждение (устраняет отставание от спринтующего игрока):**
   - При пешей ходьбе игрока Друг идёт спокойно (`~4.3 бл/с`); при спринте игрока (`5.61 бл/с`) и отрыве `> 6` блоков плавно разгоняется до `~5.85 бл/с` (`modifier <= 1.30`, с сохранением спокойного `STEP_UP_MAX_SPEED = 1.04`), выравнивая темп при сближении.
   - Цель A\* берётся с лёгким упреждением `1.5–2.0` блока вперёд по направлению бега игрока (если клетка проходима), а задержка старта сбрасывается, когда игрок сам убегает.
2. **Сглаживание маршрута по прямой (String-Pulling / LOS-срезка углов):**
   - На ровной открытой поверхности без обрывов и препятствий `TravelStepHandler` / `AStarPathExecutor` ведёт Друга напрямую к дальней видимой точке через 2–4 плоских шага вместо «лесенки» по сетке блоков (+15–25% реальной скорости и естественная траектория).
3. **Пространственная память («Дом / База» — `SpatialMemory`):**
   - Запоминание ближайших якорей базы (кровать, верстак/печка, сундук, костёр) с персистентностью и API `view.mind().home()`.

### B. Расширяемое когнитивное ядро v2.1
4. **Семантические каналы тела (`ExpressionState`):**
   - 3 независимых синхронизируемых канала (`SynchedEntityData`): `Posture`, `Gesture`, `ExpressionMood` — готовый мост под будущий встроенный 3D-движок анимаций (Этап 7).
5. **Конструктор сценариев-паттернов (`PatternBuilder`):**
   - Pure-Java fluent DSL для описания многошаговых паттернов за 8–15 строк с Look-Before-Act, таймаутами и чистым `onStop()`.
6. **Шина событий и микро-реакций (`BrainEventBus` + `ReactionRuleRegistry`):**
   - Короткие реакции на события мира без прерывания активных задач + встроенный анти-спам бюджет.
7. **Трекер поведения игрока (`OwnerBehaviorTracker`) + `ImpulseCategory` / `PersonalityProfile`:**
   - 20 Hz трекер `afkTicks`, `heldItemCategory`, `repeatedJumpCount`; модуляция оценок `UtilityDirector` профилем характера и `MindState`.

### C. Геймплейные механики, режимы и боевая тактика
8. **Собственная шкала голода как у игрока (`VitalsComponent` + `CompanionMechanicRegistry` + `HungerMechanic`):**
   - `foodLevel (0..20)`, `saturation (0..20)`, `exhaustion`: расход при беге/прыжках/работе, плавная регенерация HP при `foodLevel >= 18`, автономное питание из рюкзака при `<= 14` (`EatWhenHungryImpulse`), критический приоритет при `<= 4` (`SurvivalNode`), сохранение в NBT и `CompanionRecord`.
9. **Режимы поведения (`CompanionStance`: `FOLLOW` / `STAY` / `ASSIST`):**
   - Переключатель в `CompanionMenuScreen` + `/companion stance <follow|stay|assist>` + локализация `ru_ru` / `en_us` + сохранение в мире.
   - В режиме `STAY` Друг остаётся возле точки ожидания (радиус 8 блоков) и не телепортируется за игроком.
10. **Автоэкипировка брони и тактический отход в бою:**
    - `AutoArmorMechanic`: автоматически надевает лучшую броню из рюкзака в `HEAD / CHEST / LEGS / FEET`.
    - Тактический отход в `ProtectOwnerImpulse`: при падении HP `< 40%` отступает, ест еду из рюкзака и возвращается прикрывать владельца.

---

## Разбиение на 5 фаз (с проверкой тестами после каждой)

| Фаза | Содержание | Проверка |
|---:|---|---|
| **Фаза 1** | Темп-матчинг + упреждение за игроком + LOS-сглаживание маршрута (String-Pulling) | JUnit 5 тесты + `.\gradlew.bat build compileGametestJava` |
| **Фаза 2** | `ExpressionState` (3 канала), `PatternBuilder`, `BrainEventBus` + `ReactionRuleRegistry`, `OwnerBehaviorTracker`, `ImpulseCategory` + `PersonalityProfile`, `SpatialMemory` | JUnit 5 тесты + `.\gradlew.bat build compileGametestJava` |
| **Фаза 3** | `CompanionMechanicRegistry`, `VitalsComponent` + `HungerMechanic` + `EatWhenHungryImpulse`, `AutoArmorMechanic`, тактический отход/лечение в бою | JUnit 5 тесты + `.\gradlew.bat build compileGametestJava` |
| **Фаза 4** | `CompanionStance` (`FOLLOW`/`STAY`/`ASSIST`) + `SetStanceC2SPayload` + UI-кнопка в `CompanionMenuScreen` + `/companion stance` + персистентность | JUnit 5 тесты + `.\gradlew.bat build compileGametestJava` |
| **Фаза 5** | Новые живые сценарии в `Stage1ClientGameTest` (голод, автоброня, режим `STAY`→`FOLLOW`, база `SpatialMemory`, догон бегущего игрока), обновление документации, финальный коммит | Полный `.\gradlew.bat build runClientGameTest` (0 ошибок, 0 регрессий) |
