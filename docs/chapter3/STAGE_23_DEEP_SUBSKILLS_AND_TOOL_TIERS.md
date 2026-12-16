# Этап 23: Полная переработка навыков — 8 категорий, 52 поднавыка и тиры инструментов

**Цель этапа:** Полностью переработать механику навыков, объединив `BranchProgressionMemory` (наблюдательное обучение с нуля в 8 жизненных ветках) и `SkillRegistry` в единую глубокую систему поднавыков. В каждой из 8 категорий строится собственная подсистема: **постепенное освоение тиров инструментов** (`Деревянный -> Каменный -> Железный -> Алмазный -> Незеритовый`) и **прикладные умения** (авто-посадка саженцев, уход за огородом и компостером, рыбалка на удочку, растопка печей, активный щит и т.д.).

---

## 1. Единая архитектура прогрессии и тир-гейтов (`CompanionToolGatePolicy`)

### 1.1 Как работает прокачка
- Друг начинает с `Lv. 0` во всех 8 жизненных категориях (`BranchProgressionMemory`).
- За **наблюдение** за игроком (рубка леса, копка руд, посадка урожая, рыбалка, стройка, бой, готовка у печи) и **собственную практику** Друг получает XP в соответствующей категории (`Lv. 0..10`).
- Каждый новый уровень категории (`1..10`) даёт **`+1` Очко Мастерства этой категории** (плюс при достижении `Lv. 1` автоматически открывается стартовый базовый узел 1-го тира, например `wood_axe`, чтобы Друг сразу мог начать помогать деревянным инструментом!).
- Игрок может распределять Очки Мастерства в полноэкранном дереве навыков **`[J]`** (`CompanionSkillTreeScreen` v2) между ветками тиров инструментов и прикладных умений.

### 1.2 Расширение `SkillNodeDefinition` v2 (обратно совместимо в `com.soulmate.api.skill`)
Добавить опциональные JSON-поля в `SkillNodeDefinition`:
- `String branchId` (одна из 8 категорий: `lumberjack`, `miner`, `gardener`, `builder`, `hunter`, `explorer`, `protector`, `homemaker`)
- `int requiredBranchLevel` (`0..10`)
- `Optional<String> toolCategory` (`AXE`, `PICKAXE`, `HOE`, `SHOVEL`, `SWORD`, `SHIELD`, `BOW`, `FISHING_ROD`)
- `Optional<String> unlockedToolTier` (`WOOD`, `STONE`, `IRON`, `DIAMOND`, `NETHERITE`)
- `Set<String> grantedAbilities` (например: `"replant_saplings"`, `"tend_composter"`, `"fish_water"`, `"tend_furnace"`, `"active_shield_block"`, `"place_mine_torches"`, `"auto_replant_crops"`, `"cartographer_auto_bookmark"`)
- `String howToLearnKey` (ключ локализации для подсказки *«Как учится»*)

### 1.3 Политика тиров инструментов (`CompanionToolGatePolicy`)
Создать `src/main/java/com/soulmate/core/skill/CompanionToolGatePolicy.java`:
- Определяет `ToolTier` (`NONE < WOOD < STONE < IRON < DIAMOND < NETHERITE`) для любого `ItemStack` (с безопасной поддержкой модовых инструментов через проверку `Item` / `Tool` компонента и тегов).
- **Жёсткая интеграция в 4 точках ядра:**
  1. `InventoryComponent.equipBestToolFor(...)` — выбирает лучший инструмент **не выше** открытого `unlockedToolTier` Друга в этой категории.
  2. `WorldChestToolService.borrowHarvestToolFromChest(...)` — берёт из сундука только освоенные тиры.
  3. `AutoArmorMechanic` и выбор оружия в бою — уважает открытый тир меча/лука/щита.
  4. `CompanionEntityView.canHarvestBlock(...)` и `destroyProgressPerTick(...)` — если игрок **вручную положил** в `MAINHAND` Друга алмазную кирку, а у Друга открыта только каменная, скорость и уровень добычи ограничиваются каменным тиром, а Друг 1 раз вежливо подсказывает в чате/облачке: *«Мне ещё нужно освоить алмазную кирку в ветке Шахтёра [J]!»*.
- **Конфиг-флаг:** добавить в `SoulMateConfig.ProgressionConfig` параметр `boolean enforceToolTierGates` (по умолчанию `true` — можно выключить для «казуального» режима).

---

## 2. Полный каталог 52 поднавыков по 8 категориям (`data/soulmate/soulmate/skills/<branch>/*.json`)

Все старые 9 общих узлов навыков заменяются структурированной библиотекой из **52 data-driven JSON-узлов**:

### 1. Лесоруб (`lumberjack` — 7 поднавыков)
1. `lumberjack_wood_axe` (Lv.1, авто) — Освоение деревянного топора (`AXE:WOOD`).
2. `lumberjack_stone_axe` (Lv.2) — Освоение каменного топора (`AXE:STONE`, +10% скорость рубки).
3. `lumberjack_iron_axe` (Lv.4) — Освоение железного топора (`AXE:IRON`, +15% скорость).
4. `lumberjack_diamond_axe` (Lv.6) — Освоение алмазного топора (`AXE:DIAMOND`, +20% скорость).
5. `lumberjack_netherite_axe` (Lv.8) — Освоение незеритового топора (`AXE:NETHERITE`, +25% скорость).
6. `lumberjack_sapling_replanter` (Lv.3, умение `replant_saplings`) — **Авто-посадка саженца** того же вида дерева после срубки ствола в `ChopWoodTask`!
7. `lumberjack_timber_master` (Lv.5, умение `timber_cascade_bonus`) — Сниженный износ топора и расширенный радиус поиска деревьев (`+8m`).

### 2. Шахтёр (`miner` — 7 поднавыков)
1. `miner_wood_pickaxe` (Lv.1, авто) — Деревянная кирка (`PICKAXE:WOOD`).
2. `miner_stone_pickaxe` (Lv.2) — Каменная кирка (`PICKAXE:STONE` — открывает добычу железа/лазурита).
3. `miner_iron_pickaxe` (Lv.4) — Железная кирка (`PICKAXE:IRON` — открывает золото/редстоун/алмазы).
4. `miner_diamond_pickaxe` (Lv.6) — Алмазная кирка (`PICKAXE:DIAMOND` — открывает обсидиан/древние обломки).
5. `miner_netherite_pickaxe` (Lv.8) — Незеритовая кирка (`PICKAXE:NETHERITE`, +25% скорость копки).
6. `miner_tunnel_torchbearer` (Lv.3, умение `place_mine_torches`) — Ставит факел из рюкзака в тёмных шахтах (`light <= 4`) во время `MineBlocksTask`.
7. `miner_vein_prospector` (Lv.5, умение `vein_prospector`) — Расширенный радиус сканирования рудных жил (`+6m`) и шанс бонусной руды.

### 3. Садовод (`gardener` — 6 поднавыков)
1. `gardener_hoe_novice` (Lv.1, авто) — Деревянная/каменная мотыга (`HOE:STONE`) + сбор зрелой пшеницы/моркови/картофеля/свёклы (новый **`TendGardenTask`** / расширение `FindFoodTask`).
2. `gardener_auto_replanter` (Lv.2, умение `auto_replant_crops`) — Железная/алмазная мотыга (`HOE:DIAMOND`) + **мгновенная пересадка семян** на вспаханную грядку после сбора!
3. `gardener_berry_forager` (Lv.3, умение `forage_berries_melons`) — Сбор сладких ягод, арбузов, тыкв и какао-бобов без разрушения кустов.
4. `gardener_compost_steward` (Lv.4, умение `tend_composter`) — **Работа с компостером**: закладывает лишние семена/ростки в `ComposterBlock` и собирает костную муку!
5. `gardener_bonemeal_grower` (Lv.6, умение `use_bonemeal`) — Использует костную муку на незрелых посевах игрока.
6. `gardener_bountiful_harvest` (Lv.8, `HOE:NETHERITE`) — Шанс `+20%` дополнительного урожая при сборе.

### 4. Строитель (`builder` — 6 поднавыков)
1. `builder_scaffold_helper` (Lv.1, авто) — Безопасная постановка временных подмостков и лестниц при навигации.
2. `builder_shovel_excavator` (Lv.2, `SHOVEL:IRON` -> `NETHERITE` на Lv.5, умение `clear_area_dig`) — Освоение лопат + приказ расчистки земли/песка/гравия.
3. `builder_perimeter_lighter` (Lv.3, умение `light_home_perimeter`) — Автоматически расставляет факелы в тёмных углах вокруг Дома.
4. `builder_bridge_strider` (Lv.4, умение `safe_bridge_place`) — Аккуратно прокладывает мостики из дешёвых блоков через узкие расщелины (`1–3` блока).
5. `builder_block_supplier` (Lv.6, умение `supply_owner_blocks`) — Подкидывает игроку строительный блок из рюкзака, когда у игрока заканчивается стак в руке!
6. `builder_careful_mason` (Lv.8) — Повышенная скорость копки камня/кирпича и 0 случайного урона постройкам.

### 5. Охотник (`hunter` — 6 поднавыков)
1. `hunter_wild_forager` (Lv.1, авто) — Сбор яблок, грибов и базовой дичи вне загонов игрока.
2. `hunter_wild_hunter` (Lv.2) — Охота на диких животных (`FindFoodTask`) с аккуратным обходом именованных и огороженных ферм.
3. `hunter_angler_fishing` (Lv.3, `FISHING_ROD:WOOD`, умение `fish_water`) — **Навык рыбалки!** Новый приказ/задача **`FishWaterTask`**: Друг подходит к водоёму, берёт удочку (или одалживает из сундука), закидывает поплавок, ловит рыбу/сокровища с анимацией заброса и складывает улов в рюкзак (плюс проактивная рыбалка рядом с игроком, когда игрок сам рыбачит!).
4. `hunter_bow_hunter` (Lv.4, `BOW:IRON`, умение `ranged_bow_attack`) — Использование лука и стрел на дистанции.
5. `hunter_gourmet_butcher` (Lv.6) — `+1` бонусная единица мяса/рыбы при добыче пищи.
6. `hunter_ranch_protector` (Lv.8) — Автоматически отгоняет волков/лис от ферм игрока и приносит потерянную шерсть/яйца.

### 6. Исследователь (`explorer` — 6 поднавыков)
1. `explorer_trailblazer` (Lv.1, авто) — `+8%` скорости перемещения на открытой местности.
2. `explorer_parkour_strider` (Lv.2) — Улучшенные прыжки и безопасный спуск с уступов (`-35%` урона от падения).
3. `explorer_aqua_swimmer` (Lv.3) — Быстрое плавание и улучшенный запас воздуха под водой.
4. `explorer_cartographer` (Lv.4, умение `cartographer_auto_bookmark`) — Автоматически ставит путевые точки в `WaypointMemory` при обнаружении деревень, порталов, спавнеров и крепостей.
5. `explorer_sixth_sense` (Lv.6) — Заранее предупреждает о лаве, рыхлом снеге, скрытых криперах и глубоких обрывах.
6. `explorer_dimension_voyager` (Lv.8) — Сниженный урон от огня/падения в Незере и Энде + повышенная дистанция навигации A*.

### 7. Защитник (`protector` — 7 поднавыков)
1. `protector_wood_stone_sword` (Lv.1, авто) — Деревянный и каменный мечи (`SWORD:STONE`).
2. `protector_iron_sword_shield` (Lv.3, `SWORD:IRON`, `SHIELD:IRON`, умение `active_shield_block`) — Железный меч + **активное использование щита в `OFFHAND`** (блокирование стрел и ударов мобов!).
3. `protector_diamond_warrior` (Lv.5, `SWORD:DIAMOND`) — Алмазный меч (`+15%` урона по враждебным мобам).
4. `protector_netherite_champion` (Lv.8, `SWORD:NETHERITE`) — Незеритовый меч (`+25%` урона и сопротивление отбрасыванию).
5. `protector_marksman_archer` (Lv.4, `BOW:DIAMOND`) — Прикрытие игрока стрелами против скелетов/фантомов/гастов.
6. `protector_creeper_kiter` (Lv.6, умение `creeper_kite`) — Тактика «удар и отскок» против криперов, чтобы не провоцировать взрыв рядом с игроком и домом.
7. `protector_lifesaver_aegis` (Lv.9, умение `lifesaver_aegis`) — Когда у игрока `< 4♥`, Друг получает кратковременный рывок, перехватывает агро и прикрывает собой!

### 8. Мастер дома (`homemaker` — 7 поднавыков)
1. `homemaker_tidy_unload` (Lv.1, авто) — Аккуратная разгрузка добычи в домашние сундуки.
2. `homemaker_chest_sorter` (Lv.2, умение `thematic_chest_sort`) — Классификация предметов по сундукам (руды к рудам, дерево к дереву, еда к еде).
3. `homemaker_furnace_tender` (Lv.3, умение `tend_furnace`) — **Уход за печью/коптильней:** загружает сырую руду/мясо + уголь/доски в домашние печи и забирает готовую плавку!
4. `homemaker_tool_steward` (Lv.4) — Возвращает одолженные инструменты на место и следит за прочностью.
5. `homemaker_hearth_comfort` (Lv.5) — Ускоренное восстановление эмоций и снятие усталости/грусти у домашнего костра.
6. `homemaker_morning_chef` (Lv.7, умение `morning_chef`) — Утром дома готовит/достаёт любимую еду владельца (`OwnerPreferenceMemory`) и предлагает ему.
7. `homemaker_night_warden` (Lv.9, умение `night_door_warden`) — На закате проверяет и закрывает открытые двери дома, отгоняя мобов от порога.

---

## 3. Полноэкранный Master-Detail UI дерева навыков (`CompanionSkillTreeScreen` v2 на `[J]`)

Переработать `src/client/java/com/soulmate/client/ui/CompanionSkillTreeScreen.java`:
- **Левая/верхняя панель категорий:** 8 компактных вкладок-карточек (иконка инструмента/предмета + название + `Lv. X/10` + полоска XP + золотой бейдж нераспределённых очков `• 2`).
- **Центральный интерактивный холст (перетаскивание + зум):**
  - Отображает направленный граф поднавыков выбранной категории: верхняя магистраль тиров инструментов (`Дерево → Камень → Железо → Алмаз → Незерит`) + нижние ветки прикладных умений.
  - Золотые анимированные линии-стрелки зависимостей; визуальные статусы узлов (`Открыт` золотом, `Доступен` зелёным пульсом, `Заблокирован` серым с замком).
- **Правая панель деталей выбранного узла (Detail Drawer):**
  - Название, иконка, описание эффекта/инструмента/умения.
  - Блок *«Как Друг учится этой ветке»* (живые подсказки наблюдательного обучения).
  - Список требований (`Уровень ветки >= 3`, `Предыдущий навык`, `Очки: 1`).
  - Кнопка **`[Изучить]`** (шлёт `UnlockSkillC2SPayload`).

---

## 4. Критерии приёмки и тесты (DoD)

1. Создать `src/test/java/com/soulmate/skill/Stage23SubSkillToolGateAndAbilitiesTest.java`:
   - Загружает все **52 JSON-узла** из `data/soulmate/soulmate/skills/` и проверяет целостность графа (0 битых `prerequisites`, 0 циклов, все 8 категорий покрыты, 100% ключей в `en_us.json` и `ru_ru.json`).
   - Проверяет `CompanionToolGatePolicy`: на `Lv. 0` Друг не может экипировать топор; на `Lv. 1` (`wood_axe`) экипирует деревянный, но НЕ алмазный; после открытия `diamond_axe` экипирует алмазный.
   - Проверяет логику новых подсистем (`FishWaterTask`, `TendGardenTask`, `replant_saplings`, `tend_composter`, `tend_furnace`, `active_shield_block`).
2. `.\gradlew.bat build` — **BUILD SUCCESSFUL**, `checkApiIsolation: PASS`.
3. В клиенте: открыть `[J]`, переключить 8 категорий, изучить `lumberjack_sapling_replanter` и `hunter_angler_fishing`, убедиться в реальной посадке саженцев после рубки, работе тиров кирок и рыбалке Друга у воды.
