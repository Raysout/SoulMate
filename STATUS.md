# STATUS — Текущий статус разработки SoulMate

**Последнее обновление:** 2026-12-06  
**Текущий этап:** Этап 0 завершён → готов к переходу на **Этап 1**

---

## Прогресс по этапам

| Этап | Название | Статус | Проверено в реальной игре |
|---:|---|---|---|
| **0** | Разведка, каркас 26.3 Fabric и лаборатория | **Завершён** | Да (`runClient`, 0 ошибок мода) |
| **1** | Ядро BT + Thin Entity + Персистентность | Не начат | — |
| **2** | Онбординг, Профиль, Пол, Звуки, Скины | Не начат | — |
| **3** | Система приказов (`CompanionTaskRegistry`) + 3 действия | Не начат | — |
| **4** | Функция «Попросить» (`RequestHandlerRegistry`) | Не начат | — |
| **5** | Ветка навыков (`SkillRegistry`, data-driven) | Не начат | — |
| **6** | Чат + легковесный ИИ + `IntentBridge` | Не начат | — |
| **7** | Оптимизация, аудит расширяемости, финализация | Не начат | — |

---

## Что реально проверено на Этапе 0
- Сборка `.\gradlew.bat build --no-daemon` на JDK `25.0.5.1+2` с Gradle `9.8.2`, Loom `1.19.7`, Minecraft `26.3`, Fabric Loader `0.20.1`, Fabric API `0.169.0+26.3` — **успешно** (`BUILD SUCCESSFUL`).
- Юнит-тест `SoulMateSmokeTest` (JUnit 5) — **пройден**.
- Реальный запуск dev-клиента `.\gradlew.bat runClient` — Minecraft 26.3 открыл окно (SDL/OpenGL 3.3), загрузил `soulmate 0.1.0`, выполнил оба entrypoint (`SoulMateMod` и `SoulMateClientMod`), **0 ошибок от мода** в `run/logs/latest.log`.

## Что пока не проверялось
- Создание и загрузка игрового мира (не требуется на Этапе 0 — проверяется на Этапе 1 вместе со спавном `CompanionEntity`).
- GameTests (будут добавлены на Этапе 1+).

## Следующий шаг
Начать **Этап 1** из `ROADMAP.md`: ядро BT (`api/bt/`, `ai/bt/`), фундамент аддонов (`SoulMateAddon`, `SoulMateRegistries`, `SoulMateEvents`), тонкая сущность `CompanionEntity`, `WorldCompanionManager`, ветки `FollowOwnerNode` + `IdleLookAroundNode`, команды `/companion debug` и `/companion recall`, и JUnit 5 тесты ядра BT.
