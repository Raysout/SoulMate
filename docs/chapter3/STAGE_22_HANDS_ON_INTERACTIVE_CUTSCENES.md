# Этап 22: Hands-On интерактивные катсцены в геймплее и Mixin рук от 1-го лица

**Цель этапа:** Полностью переработать нерабочие «статичные» катсцены и взаимодействия. Сделать так, чтобы все 12 взаимодействий происходили **прямо во время живого геймплея в стиле Hands-On Delight**:
1. Друг сам подходит к игроку на нужную дистанцию и поворачивается к нему.
2. Воспроизводится короткая мини-катсцена приглашения (например, при «погладить по голове» Друг подходит вплотную и наклоняет голову; при «дай пять» — поднимает ладонь; при «обнять» — раскрывает руки).
3. Катсцена плавно переходит в **живую интерактивную Hands-On фазу**, где игрок **собственными руками от первого лица** (через `FirstPersonInteractionHandMixin`) гладит голову, хлопает по ладони, обнимает, передаёт подарок/еду или подбадривает Друга, пока оба синхронно анимируются.

**Библиотека анимаций:** Используется наш встроенный 4-слойный `ProceduralAnimationEngine` v2 + новый клиентский `FirstPersonInteractionHandMixin` (0 внешних обязательных зависимостей) + опциональный `PlayerAnimatorBridge` (`MethodHandle` soft-compat, если у игрока установлен Fabric `playerAnimator` для 3rd-person F5 анимаций игрока).

---

## 1. Ветка BT `soulmate:interactive_cutscene` (Priority 150) и 4-фазный `InteractiveCutsceneDirector`

### 1.1 Приоритет в Behavior Tree
Зарегистрировать новую ветку `InteractiveCutsceneBranchNode` в `BehaviorBranchRegistry` на **Priority `150`**:
`Survival (100) < InteractiveCutscene (150) < ActiveRequest (200) < ActiveTask (300) < Utility (400)`
- **Зачем Priority 150:**
  - Если рядом крипер, лава или критический урон — `Survival (100)` **мгновенно и безопасно** прерывает катсцену (Друг не стоит столбом под ударами!).
  - Обычные задачи (`300`) и бродяжничество (`400`) **аккуратно ставятся на паузу** на время катсцены — Друг больше не уходит посреди объятий или поглаживания!

### 1.2 4-фазный автомат `CutsceneSession` (тик 20 Hz)

Заменить старую мгновенную логику `InteractionDirector` на полноценный 4-фазный `InteractiveCutsceneDirector`:

| Фаза | Длительность | Что происходит на сервере и клиенте |
|---|---|---|
| **1. `APPROACH`** | до `120t` (6 сек) | Друг строит путь 3D A* к игроку на заданную дистанцию (`0.95m` для `pet_head`/`hug`/`pinch_cheek`/`ruffle_hair`, `1.25m` для `high_five`/`pat_shoulder`/`cheer_up`/`apologize`, `1.35m` для `give_gift`/`share_meal`, `<= 6m` к ближайшему костру для `sit_by_campfire`). По прибытии выравнивает `yBodyRot` и включает `GazeController` (`Priority.CUTSCENE`) точно на глаза игрока. Если игрок убежал `> 12m` или прошло `120t` — мягкая отмена. |
| **2. `INTRO_POSE`** | `14..18t` (0.8 сек) | Друг проигрывает мини-катсцену подготовки/приглашения (наклоняет голову к руке игрока, поднимает ладонь, раскрывает руки, протягивает ладони за подарком, виновато отворачивается при извинении). Сервер шлёт `CutscenePhaseS2CPayload(entityId, interactionId, Phase.HANDS_ON_READY, timeoutTicks = 100)`. |
| **3. `HANDS_ON_INTERACTIVE`** | до `100t` (5 сек) | **Живой Hands-On интерактив в геймплее!** Друг удерживает позу приглашения и микро-реагирует на каждое движение/нажатие игрока (клиент шлёт прогресс через `SendCutsceneInputC2SPayload`). На HUD игрока отображается ненавязчивая полупрозрачная подсказка действия и дуга прогресса (`0..100%`), а **руки игрока от первого лица** физически выполняют действие! |
| **4. `OUTRO`** | `24..32t` (1.4 сек) | Кульминационная парная анимация (счастливый кивок, хлопок «дай пять», тёплое объятие, совместный перекус, танец), частицы, голос Друга, начисление эмоций + `CharacterTraitBus.recordStimulus(...)`, отправка `InteractionFeedbackS2CPayload` и возврат к приостановленной ветке BT. |

---

## 2. Точный Hands-On интерактив для всех 12 взаимодействий

| # | ID взаимодействия | Подход + `INTRO_POSE` Друга | Интерактив игрока в `HANDS_ON_INTERACTIVE` | Анимация рук игрока (1st-Person Mixin) |
|---|---|---|---|---|
| 1 | `pet_head` | Подходит (`0.95m`), мягко наклоняет голову вперёд, прикрывает глаза (`pose_lean_head_pet`) | Зажать **ЛКМ** на голове и водить мышью влево-вправо (`0..100%`) | Правая рука вытягивается к макушке и плавно гладит в такт `dYaw / dPitch` мыши |
| 2 | `pinch_cheek` | Подходит (`0.95m`), подставляет щёку с любопытством (`pose_lean_cheek`) | Зажать **ЛКМ** на щеке и слегка потянуть мышью в сторону | Правая рука щипковым движением касается щеки |
| 3 | `ruffle_hair` | Подходит (`0.95m`), наклоняет голову (`pose_lean_head_pet`) | Зажать **ЛКМ** на макушке и быстро поводить мышью | Энергичное быстрое ерошение правой рукой |
| 4 | `pat_shoulder` | Подходит (`1.15m`), становится вполоборота (`pose_offer_shoulder`) | **2–3 коротких клика ЛКМ** (или удержание) по плечу | Ритмичные дружеские похлопывания правой ладонью |
| 5 | `hug` | Подходит (`0.95m`), раскрывает обе руки (`pose_invite_hug`) | Подойти `<= 1.4m` и зажать **ЛКМ или ПКМ** на корпусе (`1.2 сек`) | **Обе руки** игрока плавно вытягиваются вперёд и обхватывают Друга (`DUAL_ARM_HUG_WRAP`) |
| 6 | `high_five` | Подходит (`1.25m`), высоко поднимает правую ладонь (`pose_invite_high_five`) | Прицелиться в поднятую ладонь (`CompanionHitZone.RAISED_PALM`) и **нажать ЛКМ** | Быстрый замах и хлёсткий удар ладонью + звук хлопка и искры! |
| 7 | `give_gift` | Подходит (`1.35m`), протягивает обе ладони (`pose_hands_out_gift`) | Держа предмет в руке, нажать **ПКМ** по Другу (физическая передача предмета в руку Друга + метка `soulmate_gift`) | Правая рука протягивает предмет вперёд, предмет исчезает из руки игрока и появляется в `MAINHAND` Друга |
| 8 | `share_meal` | Подходит (`1.35m`), радостно смотрит на еду (`pose_hands_out_gift`) | Держа еду в руке, зажать **ПКМ** на Друге (`0.8 сек`) — делите трапезу пополам (ест и Друг, и игрок получает `+2` сытости!) | Правая рука подносит еду Другу, затем подносит к себе (частицы крошек у обоих) |
| 9 | `cheer_up` | Подходит (`1.20m`), опускает плечи и голову (`pose_sad_droop`) | Зажать **ЛКМ** на плече/голове и медленно провести (`1.5 сек`) | Мягкое успокаивающее поглаживание по плечу, Друг постепенно выпрямляется и улыбается |
| 10 | `apologize` | Подходит (`1.25m`), скрещивает руки и чуть отворачивается (`pose_offended_turn`) | Нажать **Shift (присесть/поклон)** глядя на Друга + **ПКМ** (или передать любимую еду) | Обе руки примирительно приподняты, Друг смягчается и снимает `OFFENDED` |
| 11 | `dance_together` | Подходит (`1.50m`), встаёт в ритмичную стойку (`pose_dance_ready`) | Нажать **Shift / Прыжок** в ритм `3×` (по пульсирующему кольцу ритма на HUD) | Ритмичные покачивания обеих рук в такт, на `3/3` — синхронный танец + ноты |
| 12 | `sit_by_campfire` | Идёт к ближайшему костру (`<= 6m`) и садится рядом (`pose_sit_campfire`) | Подойти к костру и присесть (**Shift**) рядом на `2 сек` (или нажать ПКМ) | Обе руки протягиваются к огню погреться (`WARM_HANDS_BY_FIRE`), восстанавливается уют и эмоции |

> **Триггер любого из 12 действий:** работает одинаково из кругового меню `[G] -> Действия`, из кнопки `[♥ Действия]`, из чата `@Имя обними / погладь / дай пять`, из прямого зажатия ЛКМ по зоне головы/щеки/плеча, а также после принятия запроса согласия (Этап 24).

---

## 3. Клиентский Mixin рук от 1-го лица + Опциональный `PlayerAnimatorBridge`

### 3.1 `soulmate.client.mixins.json` и `fabric.mod.json`
- В `src/main/resources/fabric.mod.json` добавить:
  ```json
  "mixins": [
    {
      "config": "soulmate.client.mixins.json",
      "environment": "client"
    }
  ]
  ```
- Создать `src/client/resources/soulmate.client.mixins.json` с миксином `com.soulmate.client.mixin.FirstPersonInteractionHandMixin` (цель — `net.minecraft.client.renderer.ItemInHandRenderer`, рендер руки от 1-го лица).
- **`ClientFirstPersonPoseController`:**
  - Хранит текущий `FirstPersonPoseType` (`NONE`, `PET_STROKE`, `PINCH_CHEEK`, `RUFFLE_HAIR`, `SHOULDER_PAT`, `DUAL_ARM_HUG_WRAP`, `HIGH_FIVE_SLAP`, `OFFER_GIFT_EXTEND`, `WARM_HANDS_BY_FIRE`, `DANCE_SWAY`), коэффициент плавного входа/выхода `blend (0..1)` и живые дельты мыши `smoothDeltaYaw`, `smoothDeltaPitch`.
  - В `FirstPersonInteractionHandMixin` при `blend > 0.001f` накладывает плавные `PoseStack.translate/mulPose` на правую (и при `DUAL_ARM_HUG_WRAP`/`WARM_HANDS_BY_FIRE`/`DANCE_SWAY` — на обе!) руки игрока.
  - Если `blend == 0f` — **нулевые накладные расходы**, ванильный рендер рук не затрагивается.

### 3.2 Опциональный `PlayerAnimatorBridge` (`src/client/java/com/soulmate/client/compat/anim/PlayerAnimatorBridge.java`)
- Без compile-зависимости (проверка `FabricLoader.getInstance().isModLoaded("playeranimator")` + `MethodHandle` рефлексия в `try/catch`).
- Если у пользователя установлен мод `playerAnimator` для MC 26.3, проигрывает 3rd-person анимацию игрока в F5/мультиплеере; если нет — мягко использует ванильный `player.swing(InteractionHand.MAIN_HAND)` без ошибок.

### 3.3 Новые сетевые пакеты и JSON-клипы
- **Пакеты (увеличить `PROTOCOL_VERSION` при необходимости или зафиксировать в одном контракте):**
  - `CutscenePhaseS2CPayload(int entityId, String interactionId, String phase, int timeoutTicks, float progress)`
  - `SendCutsceneInputC2SPayload(int entityId, String interactionId, float deltaProgress, float mouseDx, float mouseDy, boolean actionTriggered)`
- **Новые JSON-клипы приглашения** в `assets/soulmate/soulmate/animations/`:
  - `pose_lean_head_pet.json`, `pose_lean_cheek.json`, `pose_offer_shoulder.json`, `pose_invite_hug.json`, `pose_invite_high_five.json`, `pose_hands_out_gift.json`, `pose_sad_droop.json`, `pose_offended_turn.json`, `pose_dance_ready.json`, `pose_sit_campfire.json`.
- Расширить `CompanionHitZoneResolver` зоной `RAISED_PALM` (при активной фазе `high_five`).

---

## 4. Критерии приёмки и тесты (DoD)

1. Создать `src/test/java/com/soulmate/interaction/Stage22InteractiveCutsceneStateMachineTest.java`:
   - Проверяет полный цикл `APPROACH -> INTRO_POSE -> HANDS_ON_INTERACTIVE -> OUTRO` для `pet_head`, `hug`, `high_five`, `give_gift`, `share_meal`.
   - Проверяет немедленное прерывание катсцены при активации ветки `Survival (100)` (например, входящий урон или крипер).
   - Проверяет корректную очистку сессии при таймауте (`100t` бездействия игрока) или отходе игрока `> 12m`.
   - Проверяет физическую передачу предмета в `give_gift` (удаление из руки игрока + добавление в инвентарь Друга с меткой `soulmate_gift`) и деление еды в `share_meal`.
2. `.\gradlew.bat build` — **BUILD SUCCESSFUL**, `checkApiIsolation: PASS`.
3. **Живая проверка в клиенте (`runClient`):** вызвать «Погладить по голове» из `[G]` — Друг подходит вплотную, наклоняет голову, появляется подсказка, игрок зажимает ЛКМ и водит мышью — рука игрока от 1-го лица плавно гладит голову Друга, летят сердечки, Друг жмурится и отвечает! Проверить «Обнять» (обе руки от 1-го лица) и «Дай пять».
