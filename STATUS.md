# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-06  
**Текущий этап:** Этап 1 завершён → готов к переходу на **Этап 2**

---

## Прогресс по этапам

| Этап | Название | Статус | Проверено в реальной игре |
|---:|---|---|---|
| **0** | Разведка, каркас 26.3 Fabric и лаборатория | **Завершён** | Да (`runClient`, 0 ошибок мода) |
| **1** | Ядро BT + Thin Entity + Персистентность | **Завершён** | Да (`runClientGameTest` + JUnit 5, 0 ошибок мода) |
| **2** | Онбординг, Профиль, Пол, Звуки, Скины | Не начат | — |
| **3** | Система приказов (`CompanionTaskRegistry`) + 3 действия | Не начат | — |
| **4** | Функция «Попросить» (`RequestHandlerRegistry`) | Не начат | — |
| **5** | Ветка навыков (`SkillRegistry`, data-driven) | Не начат | — |
| **6** | Чат + легковесный ИИ + `IntentBridge` | Не начат | — |
| **7** | Оптимизация, аудит расширяемости, финализация | Не начат | — |

---

## Что реально проверено на Этапе 1
- **JUnit 5 (`.\gradlew.bat build`):** пройдены тесты `BehaviorTreeEngineTest` (6 тестов: `Blackboard` TTL/типы, прерывание веток `PrioritySelectorNode` с `onStop()`, `CooldownNode`/`TimeoutNode` с `gameTime` при троттлинге, `Sequence`/`Selector`/`Parallel`, сортировка/дубликаты `BehaviorBranchRegistry`, полный прогон `BehaviorTreeRunner` + `OwnerSensor` + `FollowOwnerNode` + `IdleLookAroundNode` + адаптивный LOD 4↔12) и `SoulMateSmokeTest`.
- **Реальный клиент Minecraft 26.3 (`.\gradlew.bat runClientGameTest`, `Stage1ClientGameTest`):**
  - Загрузка `soulmate 0.1.0` и встроенного аддона `SoulMateCoreAddon` через `soulmate_addon` (2 ветки BT, 1 сенсор).
  - Создание нового мира → автоматический спавн `CompanionEntity` через 10 тиков после `JOIN` (`gen 1`, 1 сущность).
  - Работа `BehaviorTreeRunner` + `OwnerSensor` (LOD 4t, `Blackboard` заполнен 4 ключами).
  - Команда `/companion debug` (подтверждена в чате на скриншоте и в логах).
  - Следование `FollowOwnerNode`: при перемещении игрока на 10 блоков дистанция² сократилась с `64.01` до `3.55`, затем плавный переход обратно в `soulmate:idle_look_around`.
  - Команда `/companion recall` отработала с результатом `1`.
  - Выход из мира и повторный вход в тот же сейв: сохранился тот же UUID (`gen 1`), ровно 1 сущность в мире (0 дубликатов), 0 ошибок мода в логах.

## Что осталось непроверенным / ограничения
- В `Stage1ClientGameTest` ещё не проверялись сценарии гибели Друга (кулдаун возрождения 100 тиков), межпространственного перехода (Overworld → Nether) и сценарий выгруженного чанка на дальней дистанции (код реализован в `WorldCompanionManager`, но в живой игре пока не прогонялся).
- Базовый рендерер `CompanionEntityRenderer` пока использует стандартный скин Стива и `EntityRendererRegistry` (с deprecation-предупреждением компилятора — будет заменено на полноценный рендер с `AsyncSkinManager` и слоями на Этапе 2).

## Следующий шаг
Переход к **Этапу 2** из `ROADMAP.md`: `ProfileComponent` + сетевая синхронизация C2S/S2C, `OnboardingScreen` (10-tick задержка при `configured == false`), `GenderProfileRegistry` + `VoicePack` (mono `.ogg`), `AsyncSkinManager` (`64×64` wide/slim + внешние слои + безопасная передача ≤ 24 КБ) и `CompanionVisualLayerRegistry` (`BuiltinFemaleChestLayer` + изолированный `compat/gender/WildfireGenderCompat`).
